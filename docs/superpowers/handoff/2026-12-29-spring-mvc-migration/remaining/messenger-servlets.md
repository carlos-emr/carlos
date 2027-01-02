<!--
SPDX-FileCopyrightText: 2026 CARLOS Contributors
SPDX-License-Identifier: CC-BY-4.0
-->
# Messenger writing, chart attachments, and the servlets that are not about eForms: state of the move to Spring MVC

Worktree `wt/next-msg`, base `5d85f15cabb`. Commits: `c49684a51dc` (messenger), `7aa2dc893fd` (servlets).

## Converted

- Messenger: the ten classes of the old form are `MessageComposeController`, `DocumentTransferController`, `MessageAttachmentController`, `MsgAttachPDFController` and `MessageController`, with `ComposedMessageService` and `MessageDeliveryService` for the writes. The session bean is read once by `MsgSessionBeanResolver`. A recipient such as `1-x` no longer gives a 500.
- Servlets, at the same addresses: `/form/createpdf` (`FormPrintController`), `/form/createcustomedpdf` and `/carlosrx/createcustomedpdf` (`RxPrescriptionPdfController` with `RxPrescriptionPdfComposer`, `RxPrescriptionFaxService`, `RxFaxContentLoader`, `RxSignatureResolver`), `/imageRenderingServlet` (`ui/ImageController`), `/contentRenderingServlet/**` (`RxPrescriptionQrController`).
- Gone: `/servlet/OscarDownload` (its three pages have addresses of their own) and the address of `ScatterPlotChartServlet` (no use in the public eForms, `carlos-forms`, CARLOS). Both are 404 and stand in `docs/spring-mvc-migration.md` and `differences/servlets.md`.
- `HttpMethodGuardFilter`: `createpdf` and `createcustomedpdf` are in `READ_ONLY_ACTION_NAMES`; the servlet prefixes are out of `OTHER_SERVLETS`.

## Evidence

- Old and new class got the same requests in one test before the old one was deleted. Pictures, QR code, `/form/createpdf`: 0 differences in status, headers and bytes, except the 403 page. Prescriptions, 146 requests: 134 equal, 8 not comparable (a drawn signature is used up by the first of the two), 4 different on purpose (refusals, now the standard 403 page). The random six letters before a font name in a PDF were left out of the comparison.
- Java: 54 classes, 1,633 tests in the first run (8 failures: 5 repaired, 3 of the base, see below); then 21 classes, 796 tests with all list tests, 0 failures; then 91 classes, 1,425 tests that read the source or the web.xml, 22 failures, all of the base.
- **23 failures that were there before this line** (these test methods and the code they read are unchanged since the base `5d85f15cabb`; the base itself was not run):
  - `FrmXmlUploadControllerSecurityUnitTest`, 19: its requests (`MockMultipartHttpServletRequest`) have no body, and `MultipartParts` reads the body itself, so each upload is "could not be received". The test needs a real multipart body.
  - `MessageApostropheUnitTest`, 2: it does not understand keys that are put together (`"oscarReport.CDMReport.msgFrequencyOfRelevantTests" + kind`, `LIST_TEXTS + "msgDateNotRead"`), and `msgNbOfPatientsIs` is in a constant now.
  - `EFormJspMigrationRegressionTest.shouldShowOnlyInternalPages_forEveryFormRoute`: it takes the declared page `form/form*.jsp` for a file.
  - `FullPathReWriteJspRegressionTest.shouldEncodeRuntimeQueryValues_inRewritePopupUrls`: it looks for a line that `adjustBill.jsp` does not have any more.
- Node: 637 tests, 1 failed under load (`playwright-surfaces.test.js`, a time limit); alone it passes.

## Not checked

- No browser check was run, no real fax was sent, no signature pad was used in a browser.
- The 550 eForm archives of the clinic collection were not opened in the search for the ScatterPlot address.

## Open, most important first

1. **Joined on 31 December** with the eForms and the prescriptions. For whoever meets an old name: the eForm line could add `createpdf` to `READ_ONLY_ACTION_NAMES` too: a name that stands there twice stops the class from loading (`Set.of`). `web.xml` and `OTHER_SERVLETS` change in both lines.
   The line of the printed prescription has these old names in comments: `RxViewScriptController:322`, `rx/ViewScript2.jsp:126, 252, 419, 1019`, `carlosrx/ViewScript2.jsp:124, 252, 388, 1029`, `rx/Preview2.jsp:782`, `carlosrx/Preview2.jsp:828`. `FrmCustomedPDFServlet` is now `RxPrescriptionPdfController`; `parsePositiveInt` is `RxPrescriptionPdfForm.positive`, `bindFaxContentToRecord` is `RxFaxContentLoader.load`, the clinic address is read by `PrintedPrescription.Clinic`.
   In the four pages `rx/Preview2.jsp`, `carlosrx/Preview2.jsp`, `ConsultationFormRequest.jsp` and in `EForm.java` only the `source` of the picture address changed (a literal instead of `ImageRenderingServlet.Source`).
2. `EFormPDFServlet` is the last user of `form/pdfservlet` (`FrmPDFPostValueProcessor`, `PostProcessorRegistry`); it belongs to the eForm line.
3. The scatter part of `library/chartjs/carlos-chart-draw.js` and its fixtures have no caller in Java any more. They can go with their Node tests.
4. `MsgSendDocument` and `ChartItemSelection` compare "false" and "on" exactly, as the pages send them.
5. Sonar findings left in `MsgAttachPDFController` (S3776, S1168) and its test.

## Browser checks to run

- Messenger: all `messenger-*`, `session-state-two-window-isolation`, `gap-provider-messenger-write-to-encounter`, `get-reject-dispatch-params`, `chart-message-followups`.
- Prescriptions: `rx-fax-record-binding`, `rx-fax-signature-stamp`, `rx-fax-pharmacy-phone`, `rx-print-remove-pharmacy`, `prescription-signature`, `rx-edit-discontinue`.
- Pictures and forms: `patient-photo-upload`, `consultation-consultant-validation`, `eform-render`, `eform-saved-render`, `form-print-pdf`, `form-bc-newborn`, `form-catalog-smoke`, `gap-encounter-form-data-import`.
- Downloads and charts: `direct-response-contract`, `login`, `logout-redirect`, `chart-draw`, `measurement-history`, `measurement-plot-semantics`, and those that use `lib/locked-record-measurement-checks.js`.

## For the owner, outside this line

- `.github/spotbugs/spotbugs-exclude.xml` lines 266, 749 and 754 name `GenericDownload`, `ContentRenderingServlet` and `ImageRenderingServlet`; lines 342, 737 and 987 name classes that other lines replace. The new classes have what they need at the place.
- Old class names in `scripts/coverage/floors/**`, `scripts/coverage/evidence/**`, `docs/testing/release-2026.08-verification.json`. The new classes have no coverage floor yet.
- Printing a prescription no longer stores an empty row of preferences for a user who has none (`PrescriptionQrCodeUIBean`); the answer is the same.
