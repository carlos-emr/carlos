<!--
SPDX-FileCopyrightText: 2026 CARLOS Contributors
SPDX-License-Identifier: CC-BY-4.0
-->
# Documents, inbox, forms, fax, e-mail, eForms, laboratory: what is done and what is left

Final commit: `cd68ab43681` (five commits on top of `fee9d651630`). The two patches of that time (`documents-email.patch`, `documents-fax-administration.patch`) are finished and in the branch.

**Converted (laboratory only):** forwarding rules, upload, forwarding and signing, PathNet reports, requisition window, print, typed report. New: `LabEntryController`, `ManualLabEntryService`, `PrintLabsController` and the controllers of the laboratory pages. Differences: documents-1 to 8 in `docs/superpowers/handoff/2026-12-29-spring-mvc-migration/differences/documents.md`. DEF-076, 077, 082, 083 and 084 are repaired.

## Open, the most important first

1. **E-mail: finished** (differences documents-9 and 10). All operations are in `EmailComposeController` and `ManageEmailsController`; the note of a sent e-mail and its link are one transaction (`CaseManagementManager.saveEmailNote`). Left: `EmailManager` and `EmailComposeManager` still get their services through fields, and `EmailManager.sendEmail` may hold no transaction while the mail service is asked (reason in `ControllerWritesUnitTest`). When `EmailComposeController` changes, the line number of its `logger.error` in `scripts/lib/server-log-baseline.tsv` and `scripts/fixtures/server-log-signatures-2026.08.txt` has to follow. Browser checks not run: `email-compose-send`, `eform-email-two-windows`, `eform-email-attachment-binding`, `eform-email-error`, `admin-email-config`, `email-consent-transitions`, `email-field-length`.
2. **Fax administration, "Configure Fax": finished** (differences documents-11 to 13). `ConfigureFaxController` with six addresses, `FaxAccountPersister` (one transaction), `FaxAccountSettingsService`, `FaxConnectionTestService`, `FaxAccountsViewModelAssembler`; the page only draws and declares its scripts. DEF-093 is repaired. Left for the owner: the entry of `ConfigureFaxController` in `.github/spotbugs/spotbugs-exclude.xml` names a method that is gone (now `FaxAccountValidator.keepsPassword`), and `CLAUDE.md` still says `method=testConnection` (now `POST /admin/TestFaxConnection`). Browser checks not run: `fax-configure`, `fax-configuration-save`, `consultation-fax-account-transport`, `fax-queue-admin`; the firewall engine with rule 1325 neither.
3. **"Manage Faxes": finished** (differences documents-14 and 15). `ManageFaxesController` with nine addresses, `FaxCancellationService` (asks the provider without a transaction) and `FaxJobPersister` (writes the status under a lock), `FaxPreviewService` in `fax.core` (finds a queued fax for a user, with the check of its patient that the release makes, and sends its pages), `FaxQueueViewModelAssembler` and `ManageFaxesViewModelAssembler`; the page and `faxStatusResults.jsp` only draw. Browser check not run: `fax-queue-admin`.
   **Faxing an eForm or a document: finished** (differences documents-16 and 17). `FaxController` with seven addresses; `FaxPreparationService` makes the PDF, `FaxCoverPageService` sends or drops it, `FaxSourceService` asks again at every step whose record it is, `FaxPreviewClaims` keeps in the session which file was made from what. The checks of a patient are the ones of the release. `FaxDocumentController` with `DocumentFaxValidator`. DEF-094 is repaired. Left for the owner: `.github/spotbugs/spotbugs-exclude.xml` still has an entry for `FaxController`; look whether it is needed. The four pages in `fax/` only got the new addresses and are still in `unfinished-pages.tsv`; the consultation uses `CoverPage.jsp` too. Browser checks not run: `document-viewer-fax`, `eform-toolbar-fax-recipient`, `eform-saved-render`, `annotate-document`; the firewall engine with rule 1138 neither.
4. **Classes still in the old form.** `documentManager/actions` (12, see "Stored documents" below): AddEditDocument, AddEditHtml, AnnotateDocument, CombinePDF, DocumentDelete, DocumentRefile, DocumentTextBoxes, DocumentUndelete, ManageDocument, RemoveUnavailableHrm, SaveAnnotatedDocument, StoredDocumentPageMutation. `documentManager/gate`: finished. The older inbox (`DmsInboxManageController`) is finished. The eForms are done; the form pages are in `eform.md`. Also SaveSignatureUpload, ViewLabForwardingRules. The other names are in `tables/documents-operations.tsv`, which has old address, new address, right and callers for every operation.
5. **Servlets** of this module: `FrmPDFServlet` (`/form/createpdf`), the five of the eForms (see `eform.md`), and the stored signatures of `ImageRenderingServlet`. Keep each address to the letter. Trap: without its entry in `HttpMethodGuardFilter.OTHER_SERVLETS` a GET of `createpdf` is refused, because the name begins with `create`.
6. `addNewQueue` of the documents is now in `DocumentQueueController` (`POST /documentManager/InboxManageAddQueue`).
7. Remove the dead redirect blocks in `documentManager/addDocument.jsp:38` and `documentReport.jsp:38,40,82`; helper classes that fetch their own services: `LabRequestReportLink`, `CommonLabResultData`, `ForwardingRules`, `FileUploadCheck`, `LabPDFCreator`.

## Faults that are known and not repaired

- DEF-078, 079: a new document is stored and the page says it was not (`AddEditDocumentController:566-612`); after a refusal the typed values are lost.
- DEF-081: Print of the discharge summary and of forms with `formScripts.js` does nothing (`form/formScripts.js:31-42`). DEF-080: Print on 23 form pages may be refused by the firewall (not proven).
- DEF-085: a provider who may only read documents sees an empty page (`documentReport.jsp:492`). DEF-075, 086 and 099 are repaired.
- DEF-095: a missing field or an unreadable number ends in a 500 when a general form or BC-AR 2020 is saved (`FrmFormController`, `FrmBCAR2020Controller`).
- DEF-096, 101: growth charts, an unused firewall rule. DEF-097, 098 and 100 are repaired (`eform.md`). DEF-106: installed eForms open five old page names that answer 404.

## Stored documents: state, open work and what to know

**Finished**, six commits on top of `5d85f15cabb` (joined, the last one as `f6fecb5384f`; register entries `documents-19` to `documents-23`), plus the older inbox on top of `0090d8f99f`:

| Commit | Content |
| --- | --- |
| `a4ff1a485fd` | the five classes of `documentManager/gate`: lists, reports and editor pages |
| `bcd24edb444` | the reading operations of `ManageDocument`, one address each (DEF-086); its writing operations only got their addresses |
| `42139c3b013` | incoming documents: page, five page changes, preferences (DEF-075) |
| `6e7e17b93c8` | `DocumentPreview` split into `AttachmentPickerController`, `AttachmentPreviewController`, `EFormPreviewController`, `PreparedPdfController` |
| `556a237ac9e` | document uploader and `DocumentIntakeUpload` (DEF-099); `UploadedDocumentPersister` stores the document with its link in one transaction and its places in inbox and queue in another |
| `de511dcb2b6` | Inbox Hub: `InboxhubController`, `InboxResultsLoader` (was `LabDataController`), forms with flat field names |
| (this push) | older inbox (`DmsInboxManageController` retired; 23 `@PageController` left, 506 `@Controller`): `DocumentInboxController`, `DocumentInboxLoader`, `DocumentInboxSearchForm`, `QueuedDocumentsController`, `QueuedDocumentsLoader`, `QueuedDocumentsViewModel`, `InboxPatientLinkController`, `DocumentQueueService`, `ConfirmedTransaction`, `DocumentQueueController#addQueue` |

**Finished: the older inbox (`DmsInboxManageController` retired).** All seven live operations now have their own endpoints in `moved-operations.tsv` (750 rows); dead `previewPatientDocLab` and `showPatientPreview` were removed, along with unused `oldestLab` and `InboxIndexViewModel.baseHref`.

| `method` | New address | Handler |
| --- | --- | --- |
| `updateDocStatusInQueue` | POST `/documentManager/InboxManageRemoveDocumentFromQueues` | `QueuedDocumentsController#removeFromQueues` + `DocumentQueueService` + `ConfirmedTransaction`; validates a single positive `docid` from `getParameterValues("docid")` (rejects duplicates on direct and dispatched calls) and rejects unexpected `method` |
| `getDocumentsInQueues` | GET `/documentManager/InboxManageDocumentsInQueues` | `QueuedDocumentsController#showDocuments` (`_edoc` read, `userNo` coalesced to `""`) + `QueuedDocumentsLoader` (`LinkedHashMap`) + `QueuedDocumentsViewModel` |
| `isDocumentLinkedToDemographic` | GET, POST `/documentManager/InboxManageDocumentPatient` | `InboxPatientLinkController#showPatientOfDocument` (`_edoc` read, `params = "!method"`, `X-Content-Type-Options: nosniff`) |
| `isLabLinkedToDemographic` | GET, POST `/documentManager/InboxManageLabPatient` | `InboxPatientLinkController#showPatientOfLab` (`_lab` + `_edoc` read, `params = "!method"`, `X-Content-Type-Options: nosniff`) |
| `addNewQueue` | POST `/documentManager/InboxManageAddQueue` | `DocumentQueueController#addQueue` (`_edoc` write, single trimmed non-blank `newQueueName`, explicit `TransactionTemplate`, rejects unexpected `method`) |
| `prepareForIndexPage` | GET, POST `/documentManager/InboxManageIndex` | `DocumentInboxController#showIndex` (`@ModelAttribute DocumentInboxSearchForm` trimming patient fields, `_edoc` read, `params = "!method"`) + `DocumentInboxLoader#loadIndex` |
| `prepareForContentPage` | GET `/documentManager/InboxManageContent` | `DocumentInboxController#showContent` (`_edoc` read, `params = "!method"`) + `DocumentInboxLoader#loadContent` (DEF-066 `_lab` read preserved, no new per-patient lock) |

Callers updated across JSPs/JS (`admin/addQueue.jsp`, `documentMetadataSave.js`, `oscarMDS/Index.jsp`, `oscarMDS/Page.jsp`, `oscarMDS/Search.jsp`, `oscarMDS/documentsInQueues.jsp`, `InboxhubTopbar.jsp`, `showDocument.jsp`, `labDisplay.jsp`, `labDisplayAjax.jsp`, `oscarMDSIndex.js`) and Node/Playwright scripts. `oscarMDS/Search.jsp` dropped from `jsp-raw-scriptlet-baseline.txt`, and `admin/addQueue.jsp` now clears `#newQueueName` and shows `.alert-success` only when `data && data.addNewQueue === true` (issue [#8003](https://github.com/carlos-emr/carlos/issues/8003) filed against `release/2026.08` at `857a4998ab`). Unfinished-writes entries for `DmsInboxManageController` removed (161 -> 158). Verified: 19 Java classes (274 tests, 0 failed, 0 skipped), 171 Node tests, 31 logout-log tests, 33 headless Chrome checks in `inbox-classic-list-browser-checks.js`. Independent review: 0 Critical, 0 remaining Important. Still unchecked: full Java suite, MariaDB DAO suite, full browser suite on Struts vs Spring, SonarCloud. DEF-072 remains open.

**Not begun, with the addresses that are fixed for them:**

- `AddEditDocument`: `method=html5MultiUpload` → POST `/documentManager/UploadInboxDocument` (use `UploadedDocumentPersister`; the script reads the headers `oscar_error_utf8` and `oscar_error` of a refusal: keep them); `mode=add` → `/documentManager/addDocument`; `mode=<number>` → `/documentManager/updateDocument` with the field `documentNo`. Keep: `docFile` before `filedata`; module only demographic, provider or providers; the checks of the patient and of the stored document; the reload after a save goes to `ViewDocumentReport` with `parentAjaxId`, `updateParent`, `scheduleNav`; an entirely empty request means that the file was too large; a replacement file is deleted only after a confirmed rollback (`DocumentReviewService.SaveFailure`). Public static methods used by others: `countNumOfPages`, `writeLocalFile`, `replacementFileName`. DEF-078: the chart note after the document fails when there is no role "doctor"; store document, link and note together, or the note without a role. This saves a chart note, so read `docs/chart-note-locks.md` first.
- `AddEditHtml`: `/documentManager/addHtmlDocument`, `/documentManager/updateHtmlDocument`; the published `/documentManager/addLink` stays, without `mode`. DEF-079: give the refused form back to the page (`addDocument.jsp:106`, `editDocument.jsp:110`, `addedithtmldocument.jsp:299-308,457`; "Cancel" there adds a type "null").
- Firewall for these four: rules 1086 and 1152 `^/carlos/documentManager/(?:addHtmlDocument|updateHtmlDocument)(?:[;?]|$)`, rule 1151 `(?:addDocument|updateDocument)`, and the names in rule 1099; rows in `ClinicalProseWafExclusionRegressionTest`.
- `StoredDocumentPageMutation`: `/documentManager/SplitDocumentPages`, `RotateDocument` (field `degrees` 90 or 180), `RemoveFirstDocumentPage`, all POST; refusals stay JSON, in the order 405, 400, 403, 400, 409. `docs/specs/SplitDocument2Action_java.md` and `scripts/ci/cleanroom/inventory.py` name the class.
- `ManageDocument`: the four writing operations have their addresses (`/documentManager/ManageDocumentUpdate`, `ManageDocumentRemoveProviderLink`, `ManageDocumentRefile`, `ManageDocumentAddIncoming`); their logic has to move into services. `ConfirmedTransaction` of the draft is made for its `metadataTransaction` too.
- Small classes, addresses unchanged: DocumentDelete, DocumentUndelete, DocumentRefile, DocumentTextBoxes, AnnotateDocument, SaveAnnotatedDocument, CombinePDF, RemoveUnavailableHrm; `/signature_pad/SaveSignatureUpload` stays (`source=cancel` is dead).
- Faults: DEF-078, 079, 085 (`documentReport.jsp:492` includes `addDocument.jsp`, whose redirect at 36-43 empties the page: include it only with `_edoc` w), and point 7 above. DEF-098 and DEF-100 are repaired on the branch of the eForms.

**Decisions.** Access stays by role as on the release; no check of a patient was added or removed. An operation gets the old name of its address plus the name of the operation. `Inboxhub?method=displayInboxForm` stays answered, because other pages and bookmarks use it. An unreadable number gives 400 where it was silently a default. The routing of an upload is a transaction of its own, so that a stored document is never lost because of it.

**Traps.** `ProviderInboxRoutingDao.addToProviderInbox` swallows failures: use `addToProviderInboxStrict` inside a transaction. `selectIncomingDocumentQueue` opens its own transaction and takes the lock itself: never call it inside one. `BoundedPdfTask` runs in another thread, where static mocks do not work. `EDocUtil` keeps its `documentDao` in a static field; an integration test sets and restores it. In tests autowire `DocumentDao` without a qualifier, in a constructor of the application with `@Qualifier("documentDao")`. While `HttpMethodGuardFilter` exists, a page opened by GET must not have a name that begins with add, save, delete, remove, update, submit, cancel or close.

**For whoever joins the branch:** `.github/spotbugs/spotbugs-exclude.xml` names `ManageDocumentController` (288, 293, 387-402) and `AddEditDocumentController` (182-192, 372-382, 637, 642); coverage floors still have `documentManager/gate/*`, `DocumentPreviewController`, `LabDataController` and `ManageInboxhubController`; `docs/testing/release-2026.08-node-cases.json` names old titles of tests. The lists in `scripts/ci/cleanroom/*.py` that name `LabDataController.java` are a record of the past.

**Tests.** Last run of each finished commit, 0 failed at the end: `42139c3b013` 21 classes, 432 tests; `6e7e17b93c8` 34 classes, 939 tests, and `556a237ac9e` 27 classes, 574 tests (six and five failures, repaired; only those classes and the list tests were run again: 6 classes, 138 tests); `de511dcb2b6` 35 classes, 546 tests; Node tests of the inbox and of the pages 195. The wip commit compiles (main code); nothing tests it, and `PageRouteTableUnitTest` and `PageDataUnitTest` fail with it until the lists are written again (`-Dcarlos.updateRouteSnapshot=true`). Not run: any browser check, the firewall engine, the whole suite. Browser checks for this part: `document-upload`, `document-format-matrix`, `inboxhub-*`, `inbox-*`, `get-reject-inbox-queue`, `document-queue-identity`, `document-viewer-*`, `csrf-xhr-token`.

## Decisions of the owner

- DEF-107: may opening a form go on creating missing measurement types? Proposal: yes. DEF-108: may users who only read documents combine them into one PDF? Proposal: leave it.
- `CLAUDE.md` names `method=testConnection`; the address is now `POST /admin/TestFaxConnection`.

## Traps

- The administration panel posts a form to its `action`; `formaction` does nothing there.
- Some browser scripts stay green although they count requests by an old address: search `scripts/` for every field and address that goes away.
- When `oscarMDSIndex.js` or another chart script changes, run `scripts/chart-script-integrity.js --write` and `scripts/sync-master-record-integrity.js --write`.

## Tests

On the final commit: main and test code compile; 9 classes with 122 tests, 0 failed (typed report, print, rights, address and field lists). The commits before it: 119 classes, 2,585 tests, 0 failed. DEF-083 and the print failure (DEF-082) have tests that were not seen failing without the repair; the one of DEF-084 was (Node). Not run: browser, the firewall engine, the whole suite. Browser checks for the laboratory: `lab-forwarding-rules`, `lab-forwarding-multi-recipient`, `lab-upload`, `lab-upload-rollback`, `lab-upload-signed-feed`, `lab-acknowledge`, `lab-manual-entry-cumulative`, `double-submit-lab-manual`, `lab-requisition-links`, `lab-history-medication-print`, `export-content-lab-print`, `lab-embedded-pdf`. `scripts/lab-list-file.test.js` is new and may need a row in `docs/testing/release-2026.08-node-cases.json`.
