<!--
SPDX-FileCopyrightText: 2026 CARLOS Contributors
SPDX-License-Identifier: CC-BY-4.0
-->
# Documents, inbox, forms, fax, e-mail, eForms, laboratory: what is done and what is left

Final commit: `cd68ab43681` (five commits on top of `fee9d651630`). Patches: `documents-email.patch` and `documents-fax-administration.patch`; each applies by itself to `cd68ab43681`, neither was ever compiled.

**Converted (laboratory only):** forwarding rules, upload, forwarding and signing, PathNet reports, requisition window, print, typed report. New: `LabEntryController`, `ManualLabEntryService`, `PrintLabsController` and the controllers of the laboratory pages. Differences: documents-1 to 8 in `docs/superpowers/handoff/2026-12-29-spring-mvc-migration/differences/documents.md`. DEF-076, 077, 082, 083 and 084 are repaired.

## Open, the most important first

1. **E-mail (`documents-email.patch`, 67 files, complete as a draft).** Gives each operation its address (`/email/SendEmail`, `/email/CancelEmail`, `/email/ViewSentEmail`, `/admin/ManageEmailsSearch`, `…Resend`, `…Resolve`) and contains the e-mail repairs of the release up to #7945. After applying: compile; run the classes `EmailCompose*`, `ManageEmails*`, `EmailLogDao*`, `EmailManager*`, `EmailStatusResultsJsp*`, `EmailAttachmentStaging*`, `AddEFormController*`, `ClinicalProseWafExclusionRegressionTest` and the list tests; Node `email-unconfirmed-copy` (passed with the draft), `email-compose-error-close`, `manage-emails-resolve`, `waf-exclusion-routes` (red until `/email/SendEmail` exists). If `EmailComposeController` changes, its line number 408 in `scripts/lib/server-log-baseline.tsv` and `scripts/fixtures/server-log-signatures-2026.08.txt` has to follow. The register entries are not written yet. Browser: `email-compose-send`, `eform-email-two-windows`, `eform-email-attachment-binding`, `eform-email-error`, `admin-email-config`, `email-consent-transitions`, `email-field-length`.
2. **Fax administration (`documents-fax-administration.patch`, a beginning).** `ConfigureFaxController` with six addresses and `FaxAccountsForm`, `FaxAccountValidator`, `FaxConnectionTestForm`, `FaxSettingsAnswerDto` are written. Missing: `FaxAccountSettingsService.save(user, form, language)` (check everything, write all accounts in ONE transaction, after the commit clear the retry state of each account, then start the scheduler if an active account exists; the texts stay) and `FaxConnectionTestService.test(form, language)` with its constant `RETIRED_ACCOUNT` = "This account is disabled and requires manual migration."; `configureFax.jsp` and `js/configureFax.js` (whole addresses in `data-` attributes, look at `success` after a restart: DEF-093); the tests; `pom.xml` (jspc list), firewall rule of `/admin/ManageFax`, and the scripts that name the address.
3. **`ManageFaxesController`** must stop extending `FaxController`: seven addresses `/admin/ManageFaxes…`, a service for the three writes. Then `FaxController` (preparation, sending, preview), `FaxDocumentController`. The cover page `CoverPage.jsp` loses `name="method"` of its two buttons when `/fax/QueueFax` and `/fax/CancelFax` exist.
4. **Classes still in the old form (51).** `documentManager/actions`: AddEditDocument, AddEditHtml, AnnotateDocument, CombinePDF, DmsInboxManage, DocumentDelete, DocumentIntakeUpload, DocumentPreview, DocumentRefile, DocumentTextBoxes, DocumentUndelete, FaxDocument, ManageDocument, RemoveUnavailableHrm, SaveAnnotatedDocument, StoredDocumentPageMutation, ViewDocumentUploader. `documentManager/gate`: ViewDocumentBrowserRead, ViewDocumentReportRead, ViewDocumentWrite, ViewIncomingDocuments, ViewStoredDocumentRead. `eform`: AddEForm, ManageEForm, PrintPDF, ViewEFormPage, UploadEFormAttachment. `email`: EmailCompose, EmailSend, ManageEmails, ViewConfigureEmail (patch 1). `fax`: Fax, ConfigureFax, ManageFaxes, ViewConfigureFax, ViewManageFaxes. `form`: FrmBCAR2020, Frm, FormForwardNamed, FrmForm, BpmhFormRetrieve. Also ManageInboxhub, SaveSignatureUpload, ViewLabForwardingRules. The other names are in `tables/documents-operations.tsv`, which has old address, new address, right and callers for every operation.
5. **Servlets** of this module: `FrmPDFServlet` (`/form/createpdf`), `EFormPDFServlet` (`/eform/createpdf`), the four for the PDF of an eForm (`EFormBrowserRenderPageServlet`, `EFormRenderSignatureServlet`, `EFormRenderAssetServlet`, `EFormApCacheForPdfGenerationServlet`), and the stored signatures of `ImageRenderingServlet`. Keep each address to the letter. Trap: without its entry in `HttpMethodGuardFilter.OTHER_SERVLETS` a GET of `createpdf` is refused, because the name begins with `create`.
6. `addNewQueue` of the documents belongs into `DocumentQueueController` of the administration.
7. Remove the dead redirect blocks in `documentManager/addDocument.jsp:38` and `documentReport.jsp:38,40,82`; helper classes that fetch their own services: `LabRequestReportLink`, `CommonLabResultData`, `ForwardingRules`, `FileUploadCheck`, `LabPDFCreator`.

## Faults that are known and not repaired

- DEF-075: "Incoming documents" fails for everybody in the fast mode when a provider has two blanks in the name (`incomingDocs.jsp:1323-1326`).
- DEF-078, 079: a new document is stored and the page says it was not (`AddEditDocumentController:566-612`); after a refusal the typed values are lost.
- DEF-081: Print of the discharge summary and of forms with `formScripts.js` does nothing (`form/formScripts.js:31-42`). DEF-080: Print on 23 form pages may be refused by the firewall (not proven).
- DEF-085: a provider who may only read documents sees an empty page (`documentReport.jsp:492`). DEF-086: a failure while a document is shown gives a blank page.
- DEF-093, 094, 095: restart of the fax scheduler reports success after a failure; unknown kind of fax and unreadable numbers in forms end in a 500.
- DEF-096 to 101: growth charts, refused new eForm, upload of an eForm, document uploader, a typing error, an unused firewall rule. DEF-106: installed eForms open five old page names that answer 404.

## Decisions of the owner

- DEF-107: may opening a form go on creating missing measurement types? Proposal: yes. DEF-108: may users who only read documents combine them into one PDF? Proposal: leave it.
- `CLAUDE.md` names `method=testConnection`; that changes with the fax administration.

## Traps

- The administration panel posts a form to its `action`; `formaction` does nothing there.
- Some browser scripts stay green although they count requests by an old address: search `scripts/` for every field and address that goes away.
- When `oscarMDSIndex.js` or another chart script changes, run `scripts/chart-script-integrity.js --write` and `scripts/sync-master-record-integrity.js --write`.

## Tests

On the final commit: main and test code compile; 9 classes with 122 tests, 0 failed (typed report, print, rights, address and field lists). The commits before it: 119 classes, 2,585 tests, 0 failed. DEF-083 and the print failure (DEF-082) have tests that were not seen failing without the repair; the one of DEF-084 was (Node). Not run: browser, the firewall engine, the whole suite. Browser checks for the laboratory: `lab-forwarding-rules`, `lab-forwarding-multi-recipient`, `lab-upload`, `lab-upload-rollback`, `lab-upload-signed-feed`, `lab-acknowledge`, `lab-manual-entry-cumulative`, `double-submit-lab-manual`, `lab-requisition-links`, `lab-history-medication-print`, `export-content-lab-print`, `lab-embedded-pdf`. `scripts/lab-list-file.test.js` is new and may need a row in `docs/testing/release-2026.08-node-cases.json`.

The two patches name pages and handlers that the generated lists do not have yet: after applying one, write the lists anew (`docs/web-pages.md`, step 4) and read the difference.
