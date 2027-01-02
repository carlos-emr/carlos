# Documents and inbox, forms, fax, e-mail, eForms, laboratory

The table `documents-operations.tsv` has one row per operation, `plans/documents.md` has the decisions. Classes are named without their package `io.github.carlos_emr.carlos`; pages lie below `src/main/webapp/WEB-INF/jsp`.

## State

Two patches, both for the final state of the base, the second on top of the first. Both apply, and main and tests compile with each of them (0 errors).

**`documents-1-laboratory.patch`: finished.** (The cover page of the fax, `/oscarMDS/FileReport` and `/oscarMDS/AddReportComment` are in the base already.)

- Forwarding rules: `lab.pageUtil.ForwardingRulesController` with `lab.service.ForwardingRulesService`; `/oscarMDS/ForwardingRules…` and `/admin/ForwardingRules…`, page of the administration `/admin/labForwardingRules`;
  `/admin/ForwardingRules` is gone. Repairs #6926 (MED1-D09-05: a rule without a recipient stopped the routing of every later report to that provider). A change is one transaction.
- Forwarding of reports: `mds.pageUtil.ReportForwardController` with `ReportForwardForm` and `lab.service.ReportForwardingService` (was `ReportReassign`; a forwarded report stays with the sender). `/lab/CA/ALL/Forward` is gone.
- Label of a report: `lab.pageUtil.LabLabelController`, `/lab/CA/ALL/createLabLabel` and `/lab/CA/ALL/RemoveLabLabel`.
- Link with a requisition: `lab.pageUtil.RequisitionLinkController`, `lab.service.RequisitionLinkService`, `/lab/ViewLinkReq` (GET) and `/lab/SaveRequisitionLink`.
- PathNet reports (BC): `lab.pageUtil.PathNetReportController`; new `/lab/CA/BC/LinkPathnetPatients`, `SignPathnetReport`, `SavePathnetReportNotes`. With a repair: a new report has no provider until somebody signs it, and the page left out the
  head with the only form, so nobody could sign it or write a note. New firewall rule 1190 for the notes.
- Laboratory upload: `InsideLabUploadController` with `InsideLabUploadForm` and `lab.service.LabFileImportService`; the address `/lab/CA/ALL/insideLabUpload` stays.

**Tests of the first patch: no Java test has run on the final base.** Before it was merged, forwarding rules, forwarding and the list tests ran with 788 passed and 10 failed, then 16 classes of the other portions with 12 failed cases in
`LabPatientReadSecurityUnitTest`, `RequisitionLinkControllerUnitTest`, `PathNetReportControllerUnitTest` and `InsideLabUploadPageJspIntegrationTest`. The causes are repaired (most were mistakes of the tests; two were defects: no ticked
box gave `null`, and the page of the forwarding rules accepted a retired operation). The first three of the four classes showed no failure afterwards; the fourth and the list tests were not run again.
To run first: `InsideLabUploadPageJspIntegrationTest`, `ForwardingRulesControllerUnitTest`, `UploadActionCallbackValidationUnitTest`, `UploadActionBindingSecurityUnitTest`, `AdminRoutesTest`, `InsideLabUpload…IntegrationTest` (three),
`SoapExcellerisUploadIntegrationTest`, `RepeatedLabReportUploadIntegrationTest`, `AlphaAndCdlUploadIntegrationTest`, `PhsStarUploadIntegrationTest`, `OlisLaboratoryCopyUploadIntegrationTest`, `ClinicalProseWafExclusionRegressionTest`, and the
list tests (`PageRouteTable`, `PageData`, `PageControllerWiring`, `PageControllerConstruction`, `PageControllerUsers`, `MovedOperations`, `ReturnedOutcomes`, `ControllerState`, `DeclaredRights`, `PageRoutes`, `MutatorActionGetRejectionContract`,
`HttpMethodGuardFilter`, `JspOutputEncodingPolicy`, `JspMessageListEncodingPolicy`, each `…UnitTest`).

**Node tests with both patches:** 243 in twelve files, 241 passed. `waf-exclusion-routes.test.js` is red until `page-routes.tsv` has `/email/SendEmail` (second patch). `waf-clinical-text-corpus.test.js` case 213 is red because the rule in
the firewall file names `encounter/chartspace` and the test does not; no line of these patches touches either.

Changed answers, for the list of changes and the comparison with the old version:
- 400 instead of an error page (500) for a missing or unreadable number or status: `/oscarMDS/UpdateStatus`, `/oscarMDS/AddReportComment`, `/oscarMDS/ForwardingRulesUpdate`, `/lab/ViewLinkReq`, `/lab/CA/BC/ViewReport`.
- `/lab/CA/ALL/createLabLabel` answers 204, a blank label 400. A PathNet assignment that somebody else changed meanwhile answers 409.
- Forwarding: the JSON answer has the headers of every other answer; a refused page post shows the 403, 400 or 500 page; the address of the next page carries only what that page reads; a recipient named twice is stored once.
- Forwarding rules: any status but F counts as new; one rule with "0" instead of several equal ones; "true" and "on" of `AUTO_FILE_LABS` count like "yes".
- Laboratory upload: every file has its own result, the reason of a refusal stands beside its file; GET at the upload address is 405.
- An acknowledgement of a report that was unlinked from its patient is logged without a patient instead of patient 0.

## Not finished

**`documents-2-email-unfinished.patch`, e-mail of eForms** (on top of the first patch): compiles, no test has run. `email.action.EmailComposeController` with `EmailForm` (`/email/emailComposeAction`, `/admin/ManageEmailsResend`, POST `/email/SendEmail`,
`/email/CancelEmail`), `email.admin.ManageEmailsController` with `EmailSearchForm` (`/admin/ManageEmails`, POST `ManageEmailsSearch`, `ManageEmailsResolve`, `/admin/ViewConfigureEmail`), `email.core.EmailComposeStaging`: the prepared
files of a compose window wait in the session under the key of that window. `/email/emailSendAction` is gone; both kinds of e-mail post to one address. Missing:
1. Run `EmailComposeController(Send)UnitTest`, `ManageEmailsControllerUnitTest`, `EmailComposeStagingUnitTest`, `EmailAttachmentStagingUnitTest`, `EmailComposeManager…UnitTest` (three), `EmailLogDao…` (two), `EmailStatusResultsJspIntegrationTest`,
   the page tests beside them, `AddEFormControllerFollowUpTicklerUnitTest`, `EFormFollowUpNoticeJspIntegrationTest`. Their `PageServletFixture` must be built with a `SecurityInfoManager` mock, otherwise every declared right ends in the error page.
2. Write `page-routes.tsv` and `page-data.tsv` again; add to `moved-operations.tsv`: `/admin/ManageEmails` with `fetchEmails`, `resendEmail`, `setResolved`, and `/email/emailSendAction` with its two values.
3. A case for `EmailComposeManager.areAddressesOf` (no address, or one that is not in the chart: false).
4. In `scripts/lib/server-log-baseline.tsv` and `scripts/fixtures/server-log-signatures-2026.08.txt` the line of the `logger.error` call in `EmailComposeController` is 365: change it when that line moves.
5. Node tests `email-unconfirmed-copy`, `email-compose-error-close`, `manage-emails-resolve`; browser checks `email-compose-send`, `eform-email-two-windows`, `eform-email-attachment-binding`, `admin-email-config`, `email-consent-transitions`,
   `email-field-length`. Then divide what repairs from what moves, if it can be done.

**Not done for the first patch:** the baseline of `JspOutputEncodingPolicyUnitTest` (counts went down on nine pages: `mvn test -Dtest=JspOutputEncodingPolicyUnitTest -Dcarlos.jspRawOutput.writeBaseline=true`), Checkstyle, the check of
the integrity values of changed scripts (`node scripts/chart-script-integrity.js --write`, `node scripts/sync-master-record-integrity.js --write`; `oscarMDSIndex.js` and `documentMetadataSave.js` changed), a run of the changed firewall rules
(1120, 1190, 1124 and the list 1099) with the real engine, `scripts/waf/check-clinical-policy.py` for `/oscarMDS/AddReportComment`, the browser checks of the changed pages, and whether `docs/testing/release-2026.08-node-cases.json`
(entries of `lab-preview-comment.test.js`) needs its sums again. The repair of the forwarding rules was not shown failing on the old code. Two lines of `RequisitionLinkController` are longer than 120 characters.

**Not begun:** the other 28 classes with operations: documents, fax, forms, eForms, the inbox pages (`plans/documents.md`, section 2).

## Next steps

1. Apply the first patch, write the tables, run the tests above. Then the second patch: write the tables, run its tests, finish the e-mail.
2. Add `search` (`/lab/CA/BC/ViewSearchReports`) and `choosePatient` (`/lab/CA/BC/ViewDemoSelect`), both GET and POST with `_lab` read, to `PathNetReportController` and delete their two one-page classes.
3. `SubmitLabByFormController` becomes `submit` of `lab.pageUtil.LabEntryController` (POST `/oscarMDS/SaveManualLab`), beside `show` and `showTest` of the two pages for manual entry.
4. Fax: `/fax/QueueFax`, `/fax/CancelFax`, `/fax/PreviewFax`, `/fax/FaxPageCount`, the administration; `ManageFaxes` stops extending `Fax`. Then take `name="method"` from the two buttons of `CoverPage.jsp`. `admin/faxStatusResults.jspf` becomes a `.jsp`
   and leaves the list `jspc-dispatched-fragments` in `pom.xml`, as the one for e-mails did.
5. Documents: one service for "new transaction, lock the document, ask the rights again, is the outcome known", which stands three times today (`DmsInboxManage:939-996`, `ManageDocument:569-588,667-706`).
6. Forms, eForms, then the three autosave scripts last.

Traps:
- `HttpMethodGuardFilter`: the two rows of the forwarding rules had to go, because the contract test wants a page behind every row. Add no rows.
- The rows `/lab/ViewLinkReq linkReqId`, `/lab/CA/BC/ViewIndex demo_id|submit`, `/lab/CA/BC/ViewReport cmd_save|cmd_sign` of the table are form fields, no choosers: leave them out of `moved-operations.tsv`.
- For every moved operation that is not `kept`, each mapping of the old address must refuse the old parameter (`params = "!method"` or `method!=value`).
- `@RequestParam(defaultValue = "") List<Integer>` is `null` when nothing is sent, `List<String>` is a list with one empty text: use `required = false` and handle `null`.
- The administration panel posts to the `action` of the form; a pressed button and `formaction` do not count there.
- Tests that mock `CommonLabResultData` statically need the four services it takes when it is loaded (see `FileLabsControllerUnitTest`).
- Firewall: the exact lines for the addresses to come, proven with the real engine, are in `drafts/documents/firewall-lines.md`. The rules 1200 to 1239 are written by `scripts/waf/generate-form-prose-exclusions.py`: give it a small closed table
  of the forms whose other buttons have their own address; `FormProseWafExclusionRegressionTest.render` needs the same table, and `ClinicalProseWafExclusionRegressionTest.formRoutes` must accept a group.
- `form/JSONUtil` hides a failed write: use `JsonResponseWriter`, and `ReportPdfResponse` for PDF. `NativeFormSave.receipt` and `FrmSetupForm.requireFormId` are called from other controllers: move them out.

## Found, not changed

- `lab/DemographicLab.jsp:149-163`: the button "File" (page opened without a patient) posts plain boxes to `/oscarMDS/FileLabs`, which wants JSON: always 400 (W2B-D01-04 in #6926).
- `ProviderInboxRoutingDaoImpl:166`: a rule without a recipient that is already stored still stops the routing to that provider; a small migration that puts "0" there would do.
- `oscarMDS/Index.jsp:163`: the form with the relative action `ReportReassign` is submitted by nothing. `documentManager/showDocument.jsp:756-758`: "Send to MRP" is hidden for good.
- `HttpMethodGuardFilter:136,137` and two names of cases in its test still say `ReportReassignController`; the filter goes anyway.
- Unused hidden fields (`labType<id>CML`, `favorites`, `providerNo`) in the forward forms of the report pages; the hidden input `emailConsentStatus` in `email/emailCompose.jsp` is read only by browser checks.
- `/form/SetupForm?formName=VTForm` creates missing reference data (measurement types, validations) on a GET.
- `ManageTemplatesController:111` asks the condition `mutation` twice. `EmailAttachmentSettings.sanitizeChartOption` has no caller.
- Texts only in English: `email/emailCompose.jsp` (address refusal, retirement of the form), `admin/emailStatusResults.jsp`, `admin/faxStatusResults.jspf:63`, `js/manageFaxes.js:251-260`, `lab/LinkReq.jsp`, `lab/CA/ALL/labDisplay.jsp:1335,1838`,
  `share/javascript/oscarMDSIndex.js:931-945`, `form/formselect.jsp:126,128`, `fieldnotereport*.jsp`, `documentManager/MultiPageDocDisplay.jsp:337-339`, `AddEForm:591-607`, `AnnotateDocument:112,125`.
- Firewall rule 1119 (`ViewIncomingDocs`, `documentDescription`) has no sender: decide it with the incoming documents.
- Old page names that public eForms open and that answer 404: `../dms/documentReport.jsp`, `../documentManager/documentReport.jsp`, `../lab/CumulativeLabValues.jsp`, `../lab/CumulativeLabValues3.jsp`, `../lab/DemographicLab.jsp`,
  `../form/forwardshortcutname.jsp`. Proposal: entries of `LegacyPageRedirectFilter`; the parameters fit.
- Nothing reaches `/form/AddRHWorkFlow` and `/eform/efmpatientformlistsingle` (#7034).
