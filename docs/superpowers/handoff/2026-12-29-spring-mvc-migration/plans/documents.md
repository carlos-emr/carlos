# Module `documents`: what is left and how to do it

Documents and inbox, forms, fax, e-mail, eForms, laboratory. The table `documents-operations.tsv` has one row per operation: old address and value, new address, HTTP method, right, handler, callers, tests, firewall. This page has
what the table cannot say: the decisions, how the classes are divided, callers that build an address from parts, and the defects to repair on the way. It was read in the source, so a test comes before every repair.

Line numbers are those of the tree before the split (part 1); search for the text beside them. Java paths start at the package root `io.github.carlos_emr.carlos`; `jsp/` = `src/main/webapp/WEB-INF/jsp/`; `js/`, `share/` and `eform/` lie
below `src/main/webapp/`. `labDisplay.jsp` without a directory is `lab/CA/ALL/labDisplay.jsp`; class names stand without "Controller". "Frozen" = installed eForms, stored settings or outside systems use the address: it stays.

**Done** (names as they are in the code; sections 2 to 6 still describe these classes where a note helps with the rest): filing (`FileLabs`), status and comment of a report (`ReportStatusUpdate`), forwarding rules
(`ForwardingRules` with `ForwardingRulesService`), forwarding of reports (`ReportForward` with `ReportForwardingService`, was `ReportReassign`: a forwarded report stays with the sender), label (`LabLabel`), link with a requisition
(`RequisitionLink` with `RequisitionLinkService`), PathNet reports (`PathNetReport`), laboratory upload (`InsideLabUpload` with `LabFileImportService`), the buttons of `CoverPage.jsp`. **Compiled, untested:** e-mail (`EmailCompose`,
`ManageEmails`). **Everything else is open:** see section 2.

## 1. Decisions

Decided:

1. **Second names of four eForm addresses** (`/eform/efmPrintPDF`, `/eform/efmOpenEformByName`, `/eform/rtlPreventions`, `/library/eforms/signatureControl`): all four stay, on the handlers of the frozen names with `.do`
   or `.jsp`: frozen.
2. **The link in the REST answer keeps its text** (`ConsultationWebService:892`, `documentManager/ManageDocument?method=display&doc_no=`), which outside programs store. The old address stays for this one value: a small GET handler forwards
   `method=display` to `/documentManager/ManageDocumentDisplay` and answers 404 itself to everything else (a condition on the mapping would answer 400); a POST is 405. New test for the text of the answer: none holds it today.
   `MovedOperationsUnitTest` knows both things this needs: an old address that only forwards one kept value (other rows of it were moved, 14 here), and two values in one condition: at `/web/inboxhub/Inboxhub`
   the mapping is `params = {"method!=displayInboxList", "method!=displayInboxView"}`, because the frozen `method=displayInboxForm` goes on working there.
3. **The three autosave scripts go** (`share/javascript/forms/forms-timed-autosave.js`, `form-revision-autosave.js`, `form-saved-revision.js`) with the branch `submit=autosaveAjax` and their tests, in a commit of their own at the
   end: `src/test/javascript/forms-timed-autosave-cleanroom.test.js` and `scripts/forms-timed-autosave.test.js` whole, `scripts/demographic-measurement-modal.test.js:53` and `scripts/native-form-runtime.test.js:544` only the parts
   that load them. With it change `debian/copyright:120-121`, `docs/native-forms/dependencies.md:35`, `docs/native-forms/implementation.md:30-50`, and nothing else: `scripts/ci/cleanroom/inventory.py`, `verify_provenance.py` and
   `seal_relay.py` are records and stay as they are, also for files that get a new name; so does everything below `docs/security/cleanroom`. Their test fixes the numbers (`scripts/ci/cleanroom/tests/test_cleanroom_v2.py:50,55-57`), and
   `prepare_cleanroom_tree.py:1204` skips what is missing. Afterwards run `scripts/ci/check_gpl2_only_compliance.py`, the clean-room tests and `release-scope-audit.py`; if one asks for the files, they stay, only the branch goes.
4. **"Incoming documents": a GET stores nothing, a choice made on the page is stored by its POST.** Not even the row with the default is written: only the two functions that write these rows read
   them, the queue has always worked without one, and no browser check needs them. Prove for each of the three choices: changed on the page it is stored; given in an address it counts for this page alone, also behind the waiting pages, a
   page action and a filing. The only link that carries a value is `IncomingDocumentCapacityResponse.readOnlyUrl:34-48`:
   `queueId`, and `entryMode` when it is Normal or Fast (used at :195, :213, :233, :252, :327, :387 and in `ManageDocument:1769,1859`). The menu (`InboxhubTopbar.jsp:80`) sends none, `imageType` and `defaultQueue` stand in no link,
   `showDocument.jsp:194` only reads. Two gaps to close:
   - `PdfInfoForm` (`incomingDocs.jsp:988-998`) is sent by nine functions (:445-563); six of them open the next document or run a page action, and always with all three values as shown: the next click would store a value that came from an
     address. So its fields `queueId`, `imageType`, `entryMode` hold the values of this window and are never stored; `setQueue`, `setImageType`, `setEntryMode` (:448-463) fill fields of their own (`defaultQueue`, `defaultImageType`,
     `defaultEntryMode`), the only ones a POST stores. An unknown value is ignored by a GET and is 400 for a POST. The right stays `_edoc:r` with access to the queue.
   - `imageType` is lost behind a waiting page and a filing. It is added to `readOnlyUrl`, to the filing form (`incomingDocs.jsp:1148-1158`) and to the closed lists of `js/incomingDocumentPageCountWait.js:12-18` and
     `js/incomingDocumentFiling.js:46-52`. With them change the lists of field names in `scripts/incoming-pdf-extraction-playwright-checks.js:146`, `scripts/lib/incoming-page-edit-capacity-check.js:13,32`,
     `scripts/incoming-page-edit-capacity-check.test.js:14,20`, `scripts/incoming-document-filing.test.js:166-173`, and the comment in `scripts/lib/provider-navigation-fixture.js:77`.
5. **Old page names that public eForms open: not in this work.** They are in the notes under "Found, not changed".

**General rules, applied here:**
- An address without a useful default goes (404, no redirect). 18 addresses disappear, a nineteenth keeps one value: table in section 5. None of the 18 is frozen. `/lab/ViewCumulativeLabValues` and `…3` are two different pages, both linked.
- Values that only name what the address does anyway are `data`: `displayInboxForm` (frozen), `fetch`, `showEmailManager`, `prepareComposeEFormMailer`, `executeUpload`, `save` of
  `/form/SubmitForm`, `graph`, `view`, `ajaxcall`, `OTHER`, `IPAD`. Our callers drop them, the address goes on ignoring them; only values that chose another operation are refused with 400.
- Every operation keeps exactly the check that stood in its branch. A check that writes an audit row or refuses in its own form (JSON) stays in the handler, and the address declares `@RequiresSignIn` with the reason. A function
  without a button stays, a branch that nothing can reach goes with its tests. The branch `previewPatientDocLab` of the inbox goes with the function that nobody calls (`documentsInQueues.jsp:2233-2260`); this answers
  #2659 and its entry in #3060 ("retire or map"). `submit=printAll` and every other print value of `/form/formname` and `/eform/efmPrintPDF` goes; the last one answers point 8 of #7149.
- The 69 form pages get three addresses, `/form/SaveForm`, `/form/SaveFormAndClose`, `/form/SaveFormAndPrint`; the eight buttons with `printAll` post to `/form/createpdf` like the button for one page beside
  them (nothing is stored, as today). The protocol of the form engine (`/form/native…`: `view`, `open`, `action`, and
  `operation` in the JSON) stays, no rows. `/form/cdsUpload` belongs to the module `demographic`.

## 2. The operation classes

No class has a static field that changes. Lines in brackets.

**Documents**
- `ManageDocument` (2,661): `method` through the map `ACTIONS` (:212-252, exact); unknown shows `failure.jsp`. Shared: `directResponse` (:323), `writeMetadataFailure` (:591), a transaction by hand (:569-588). **Three
  controllers:** incoming documents (show, preview, file, and the page actions of `ViewIncomingDocs`); metadata, links, refile; viewing. Pictures of pages and their cache (:935-943, :963-989, :1071-1094) become a service, which
  `StoredDocumentPageMutationService:125` uses too. Without a caller, go: `getDocPageNumber` (:1323-1351, settles that point of #2653/#6876), `countNumOfPages` (:2172), the answer `displaySingleDoc` (:263).
- `DmsInboxManage` (1,213): `method`, exact (:160-193); **Three controllers:** inbox pages, writes to queues, link checks.
- `ManageInboxhub` (340): `method`, unknown shows the form. Three handlers, each asks the same right. `inboxhub/inboxdata/LabDataController` is a helper made with `new` (:162,294): becomes a `…Loader` and a constructor argument.
- `DocumentPreview` (987): `method` in any case (:215-238), empty = consultation picker, unknown = blank 400. **Two controllers:** three pickers, six previews. `renderFormPDF` hands request and response to a service.
- `AddEditDocument` (1,615): `method` for the older uploader (:178-304), else `mode` (:382-420); about 25 form fields. `AddEditHtml` (627): `mode` (:167) behind two addresses, one page for both (`addedithtmldocument.jsp:67-81`),
  seven fields nobody reads. **One controller** for adding and changing documents, HTML pages and links; writing and checking the file (:326, :879-895) becomes a service; `UploadInboxDocument` goes to `DocumentIntakeUpload`.
  `storeDocumentInDatabase` (:972) has no caller: goes.
- `StoredDocumentPageMutation` (211): closed enum; the order 405, 400 (operation), 403, 400 (number), 409 stays; three handlers over one method. `DocumentIntakeUpload` (305): upload and two stored choices. Both are clean-room
  files, as are `share/javascript/sorter.js` and `Split.jsp`: `scripts/ci/check_gpl2_only_compliance.py` and `docs/specs/SplitDocument2Action_java.md` follow a new name or place; the records do not (question 3).
- `ViewIncomingDocuments`: the work stands in `incomingDocs.jsp:174-237` (`pdfAction`; own 405, 403, 400, 409, waiting pages) and moves into five handlers. The page is also the next page after a filing.

**Forms**
- `Frm` (415): `submit` in any case; three values only read (`_form:r`), the others write (`_form:w`). Checks and copying of older pages (:124-291) become one private method for three handlers; the JSON branch (:356-382) and
  `update=true` (:200-233) go. `findActionValue` of `FrmRecordHelp:557` keeps only save, exit and printall for this class.
- `FrmForm` (779): `submit=exit` or save; own transaction in `saveFormAndMeasurements`. Two handlers; checking and saving move into a service, unchanged.
- `FrmBCAR2020` (170): exact (:67-75). Three POST handlers. The commit names #7101; a test shows 405 and nothing changed for GET.
- `FrmSelect` (287): `forward`; four POST handlers, all lead to `/form/setupSelect`. `FormForwardNamed`: `saved=true` becomes `/form/FormSaved`. `NativeHandlers`: `format=csv` becomes `/form/nativeHandlersExport`.
- `BpmhFormRetrieve` (602): `method` = review, save, print by POST, everything else shows. The field `bpmhFormHandler` (:75) becomes a local object; the SERIALIZABLE transaction (:578-584) and the save move into a service.
  `form.drugs[n].x` and `bpmhRowIndex` (:71, :231-254, :265-305) only serve pages opened before an older update: they go with their tests.

**Fax**
- `Fax` (1,636): `method`, exact (:186-226); 11 bound fields (`FaxForm`). **Three controllers:** preparation (`PrepareFax`, `CancelStagedEFormFax`), sending (`QueueFax`, `CancelFax`), preview. The claims on files and their lock (:125-143,
  :1488-1526) become a singleton of their own. It is not one lock for all but one object per session id; the comment there says that the single one was tried first. `web/OscarSessionListener:87-92` clears it when a session
  ends, in the same way as the bean asked just before it (:79-85). The name of the session attribute stays. (The claims now stand in `fax/action/FaxPreviewClaimLocks`.) Authorised path, stream and page count become a service that the administration uses too.
- `ManageFaxes` (428, `extends FaxController` :80): stops extending; of `super.execute()` only `getPageCount` is really used. `ConfigureFax` (769): five handlers; `maskPasswordForDisplay` and its constant (used by
  `configureFax.jsp:87,380`) move into a class without web types. `docs/fax-provider-configuration-and-ux.md:52,53,78` and `CLAUDE.md` name the old addresses.
- **`jsp/fax/CoverPage.jsp` is shared with the module `chart`.** The two addresses by kind and the buttons with `formaction` are there. The buttons still carry `name="method"` (`queue`, `cancel`), because `/fax/faxAction` reads it: take
  the names away when `/fax/QueueFax` and `/fax/CancelFax` exist. The consultation has its own two addresses, `/encounter/oscarConsultationRequest/ConsultationFormFaxQueue` and `…FaxCancel`.

**E-mail**
- Written: `EmailCompose` (compose for an eForm, open a copy, send, cancel) and `ManageEmails` (page, search, resolve, set-up of the accounts). `/email/SendEmail` serves both kinds of e-mail, `/email/emailSendAction` is gone.

**eForms**
- `AddEForm` (1,121): one handler. The flags (:343-361) are data; `followOnStep` (:193) becomes an argument. `addEmailAttachments` (:1087) has no caller: goes. The address stands in every stored eForm (`eform/data/EForm:370`).
- `ManageEForm` (171): takes the first file whatever its field is called (:154-157). `PrintPDF` (238): only the graph stays.
- `ViewEFormPage` (117): one handler for 24 addresses through the table `EFormViewRoutes`: one handler per address. The field notes become a controller of their own; their writes and download headers stand in the pages
  (`fieldnoteselect.jsp:47-50`, `fieldnotereportdetail.jsp:65-82`).

**Laboratory**
- `SubmitLabByForm` (364): save, address `/oscarMDS/SaveManualLab`. It joins the pages `/oscarMDS/ViewCreateLab` and `ViewCreateLabTest` in one `lab.pageUtil.LabEntryController` (`show`, `showTest`, `submit`). `MovedOperations` rows as in the table.
- Small joins that are left: `FileLabsOnBehalf` belongs into `FileLabs`; `/lab/CA/BC/ViewSearchReports` and `/lab/CA/BC/ViewDemoSelect` belong into `PathNetReport` as `search` and `choosePatient` (addresses unchanged).

**One address, two handlers by HTTP method:** `/documentManager/ViewIncomingDocs` (GET shows, POST stores the choices), `/lab/labUpload` (GET form, POST stores the file). Once their writes have addresses of their own, these pages answer
GET alone: `fieldnoteselect`, `/oscarMDS/ForwardingRules`, `/admin/ManageEmails`, `/lab/CA/BC/ViewIndex`, `ViewReport`, `/lab/ViewLinkReq`.
**Commits that only move code** (first): page pictures, storing of files, claims and preview of the fax, saving of `FrmForm` and BPMH.
**No operation, but not the simple form:**
- `ViewForm` (wildcard `/form/*`; a declared address always wins, so the new `/form/…` names need no entry in `FormViewRoutes`. Look whether its closed list can be named address by address: then the only wildcard of the application and
  its 25 lines in `PageHandlerMapping` go; if the list is too long to read, leave it), `ReportMacro` (438), `FrmXmlUpload` (319), `ImageUpload` (391),
  `HtmlUpload` (245), three `LabUpload` classes, `FrmFormRHPrevention` (213, own transaction), `CombinePDF` (transaction by hand :99-103), `ViewDocumentWrite` (four pages, one method).
- 405 stands before the right in all eForm library classes, in the fax and in `DocumentIntakeUpload`; `EmailSend`, `AddEditHtml`, `ForwardingRules`, `SubmitLabByForm` ask the right first. `@PostMapping` makes it 405 first everywhere.

## 3. Addresses and parameters made from parts

| where | what it does | what to do |
|---|---|---|
| `js/documentImageLoader.js:21-22`, `incomingDocumentCapacityWait.js:9-16`, `incomingDocumentFiling.js:10,44`, `incomingDocumentPageEditWait.js:8,13`, `incomingDocumentPageCountWait.js:10` | do nothing unless path and `method` or `pdfAction` are on their list | new closed lists |
| `js/documentMetadataSave.js:108,130,149,181-186,198,226-239` | one address, operation in the body; looks for the hidden `method` | address per operation; the check goes |
| `share/javascript/oscarMDSIndex.js:639,691,753`, `share/javascript/sorter.js:434,579`, `documentsInQueues.jsp:313-323` | `'method=' + method` for turn and remove | closed map to three addresses |
| `oscarMDSIndex.js:1514,1995,2430,2727,2772-2777`, `documentsInQueues.jsp:174,1631,2071`, `showDocument.jsp:362,1044`, `labDisplay.jsp:757,1355`, `labDisplayAjax.jsp:274`, `MultiPageDocDisplay.jsp:356-361`, `addQueue.jsp:143`, `documentUploader.jsp:68,190,316,321` | address on one line, `method` on another | new address |
| `oscarMDSIndex.js:890,928` | `url.includes("FileLabs")` decides between "filed" and "forwarded" | nothing: filing several keeps its address |
| `labDisplay.jsp:1312-1326`, `labDisplayAjax.jsp:388-428` | one function for storing and removing a label | the address comes in as an argument |
| `oscarMDS/Index.jsp:421,442,556,717`, `oscarMDS/Search.jsp:71-99,141` | `method` is the first parameter of a query; the search sends it in the query and as a field | new addresses, both go |
| `incomingDocs.jsp:472,485,1145` | `"Rotate" + degrees`; relative action `ManageDocument` | whole addresses, degrees as data |
| `IncomingDocumentCapacityResponse:237,354-364`, `EFormRenderCapacityResponse:32-39`, `FaxController:973-979`, `FaxDocumentController:247`, `AddEFormController:848-852,881` | waiting pages and hand-offs, repeat every parameter of the request | take the address of the operation; `method` leaves the lists |
| `attachDocument.jsp:266-287,556-789`, `eform_floating_toolbar.js:1387,1550`, `js/document-preview-retry.js:81-82` | the preview is one text of parameters; the retry reads `method` from it | address and parameters apart, retry by kind |
| `html5AddDocuments.jsp:310,394`, `emailCompose.jsp:264-274,665,673,1094`, `manageEmails.jsp:217,247,281,302`, `manageFaxes.js:74,100,112,172,220,254,276`, `configureFax.js:53,106,153,177,216` | address of the form or of the settings for every action | whole addresses in `data-…` or in the settings |
| `js/formBCAR2020Record.js:20-34,614,627,1207,1236` | makes the page addresses with `replace(/BCAR2020$/, …)`; sets the field `method` | base address as data, `formaction` per button |
| `fieldnotereport.jsp:128-138,299,302`, `fieldnoteselect.jsp:65-79`, `documentReport.jsp:649` | relative addresses; `method` = view or download | whole addresses |
| `form/engine/handlers.jsp:56` with `AvailabilityPage:158` | adds `format=csv` to the address of the page | address of its own |
| `oscarMDS/SelectProvider.jsp:82-150`, `lab/CA/BC/demo_select.jsp:106` with `index.jsp:88-95` | send the form of the window that opened them | stays; the form has the new address |
| `administration/index.jsp:496-535` | sends every form of the panel to its attribute `action`, so `formaction` does nothing there | in panel pages (`labforwardingrules.jsp`, `configureFax.jsp`) the script sets the action |

- **Pages of the old forms.** 76 files name `/form/formname`. 69 have a form for it, with a hidden field `submit` that starts as `exit`: so Enter in a text field saves and closes, and `SaveFormAndClose` becomes the action of
  the form. 51 set the field in a script of their own, 18 through `form/formScripts.js:27,31-42,65,83`; `reset()` writes the action back in about 30. All get one shared script with the three addresses.
  `formlabreq07.jsp:140-146` and others add `?__title=…&__cfgfile=…`. `addRhInjection.jsp:147` and `formRhImmuneGlobulin.jsp:177` keep the address in `var action`. The two prescription previews only wear it, their scripts
  set another address before every send. That one goes into the form: `/form/createcustomedpdf` in `rx/Preview2.jsp:430` (`rx/ViewScript2.jsp:475,516,608`), `/carlosrx/createcustomedpdf` in `carlosrx/Preview2.jsp:463`
  (`carlosrx/ViewScript2.jsp:481,540,646`).
- **`NativeFormRouter.claim` (:68-108) must know every new writing address in the same commit**, otherwise a window that was open when a form package was installed writes into the table of the package. A small map at the start:
  the three `SaveForm…` to `/form/formname`, `SubmitFormAndExit` to `/form/SubmitForm`, `FormSaved` to `/form/forwardname`, the `BCAR2020…` and `formBPMH…` addresses to their pages. The old names stay in the router.
- **Checks that stay green when they are forgotten**, because they answer or count requests by the old address: `consultation-fax-account-transport-playwright-checks.js:56,87-96`, `admin-email-config-playwright-checks.js:404-411,430`,
  `manage-faxes-search.test.js:42-50`, `fax-queue-admin-playwright-checks.js:117,365-371`, `document-image-loader.test.js:186`, `document-metadata-save.test.js:98` (cuts the page at `function showPatientPreview`, which goes),
  `lib/authz-read-routes.js:64,117,169,219,257,308`, `authz-read-patient-lock-playwright-checks.js:266`. All others wait for the request and fail loudly; they are in the column `callers`.
- No check of this module keeps a test away from SRFax or a mail server by an address or `method=`: SRFax needs `SRFAX_LIVE` or `FAX_CONFIG_PROBE_SRFAX`, e-mail goes to a local SMTP server.
- **Firewall:** in `REQUEST-900-EXCLUSION-RULES-BEFORE-CRS.conf` the list 1099 (:1282) and the rules of `ManageFax` (:1002), `addEditHtml` (:1201, :2474), `formBPMH` (:1580), `ManageDocument` (:1761), `UpdateStatus` (:1785),
  `emailSendAction` (:1859), `faxAction` (:2226), `addEditDocument` (:2442); in `REQUEST-901…` `BCAR2020` (:41), `SubmitForm` (:656) and the 37 rules by `form_class`, which `scripts/waf/generate-form-prose-exclusions.py:305` writes;
  in `RESPONSE-999…` the text :43-44 (:95-100 looks only at `test_<n>.labnotes` and stays). Which new address needs which rule: column `firewall`. With them `check-clinical-policy.py`, `waf-clinical-text-corpus.test.js:482,486`,
  `ClinicalProseWafExclusionRegressionTest`, `CredentialFormWafExclusionRegressionTest:97`.
- **Other lists:** `MutatorActionGetRejectionContractUnitTest` names many of these classes (search by class name; do not add rows, the test goes with the filter): AddEForm, AddEditDocument, AddEditHtml, BpmhFormRetrieve, ConfigureFax, DmsInboxManage, DocumentIntakeUpload, EmailSend, Fax,
  ForwardingRules, Frm, FrmSelect, ManageDocument, ManageEForm, ManageEmails, ManageFaxes, SaveSignatureUpload, StoredDocumentPageMutation, ViewIncomingDocuments. The sums of the changed scripts in
  `scripts/chart-script-integrity.js`; `scripts/playwright-suite.json`. `HttpMethodGuardFilter:220,237,238,258` stays as it is.
  `web.xml:429,462`, the rates in `carlos.properties:1516-1541`, `LoginFilter` name only addresses that stay.
- **Checks that press a button found by `name="method"`** fail loudly and change with the page: `bpmh-form-playwright-checks.js:88,215,226,243,305`, `rx-medication-preservation-playwright-checks.js:313,334,348`,
  `waf-clinical-text-corpus-playwright-checks.js:768`, `phone-input-browser-check.js:60-61`.
- **Lines of other modules that change with these addresses** (they only learn the names): chart `DocumentBlockLoader:127`, `EconsultBlockLoader:54`, `EctDisplayDocsController:184`, `EctDisplayEconsultController:130`, `noteBrowser.jsp:302`
  (`/documentManager/ManageDocumentDisplay`), `ConsultationFormRequest.jsp:2733,2744,4020`, `casemgmt/ChartNotesAjax.jsp:648` (`/admin/ManageEmailsResend`); admin: `addQueue.jsp`, `configureFax.jsp`, `manageFaxes.jsp`,
  `manageEmails.jsp`, `labforwardingrules.jsp`, `administration/leftNav.jspf:819`; both `Preview2.jsp`; `OscarSessionListener`. 
- **Lines in these pages that belong to other modules:** admin `incomingDocs.jsp:934-935`; bc-commn `CreateLab.jsp:132`, `oscarMDS/Search.jsp:106`, `InboxhubForm.jsp:1687`; rx `formRhImmuneGlobulin.jsp:612-622,672`.

## 4. What the programs cannot do

- **Uploads:** `AddEditDocument` (field `docFile` before `filedata`; its answer `input` is `uploadInput.jsp`, whose line 41 asks for `method=html5MultiUpload` to answer 400 with the header `oscar_error`: `UploadInboxDocument`
  answers so itself, without the text in the error page, #3572), `DocumentIntakeUpload`, `ManageEForm`, `HtmlUpload`, `ImageUpload`, `FrmXmlUpload`, `InsideLabUpload` (several files), three `LabUpload`.
  Clients outside read the answers of `/lab/newLabUpload`, `/lab/CMLlabUpload` and `/lab/CA/ALL/insideLabUpload`; `/lab/labUpload` is the page of PathNet.
- **Nested names:** `query.*` of the inbox, sent only by `InboxhubForm.jsp:60-225,497,1433,1488,1511` (the frozen link sends `method` alone), and `form.*` of BPMH (`formBPMH.jsp:159,160,164,289,511,529`): flat names; with them
  firewall rule 1146, `check-clinical-policy.py:844,2429`, `waf-clinical-text-corpus-playwright-checks.js:765,791`, four `scripts/inbox*` checks. `value(…)` of `/form/SubmitForm` stays: read as a map, also by `NativeFormRouter:76`.
- **Base classes with hooks:** `FormRouteController` (`answer`, flag `writes`, final `execute`; seven classes), `BaseEFormViewController` (four), `ViewDocumentReadController` (`afterPrivilegeGranted`; four),
  `AbstractEmbeddedLabDocumentController` (two), `ManageFaxes extends Fax`.
- **Controllers used by other code:** `DisplayImageController.getImageFile` (`EFormPdfRenderGrantScanner:474`, `EFormAssetReferences:598`, `EFormPdfAssetUrlRewriter:552`, `EFormRenderAssetServlet:138`) and `.getFiles`
  (`EFormsService:125`); `ImageUploadController.getImageFolder` (`EFormExportZip:334`); `FaxController` (`OscarSessionListener:88`); `ConfigureFaxController.maskPasswordForDisplay` (`configureFax.jsp:87,380`);
  `FrmSetupFormController.requireFormId` (`FrmFormController:176`); `ManageDocumentController.deleteCacheVersionChecked` (`StoredDocumentPageMutationService:125`); `NativeFormController.POLICY` (`NativeHandlers:54`,
  `NativeHistory:57`); `FormRouteController.reads` (`NativeFormAddressFilter:81`, `NativeForm`, `NativeHandlers`); `NativeFormSaveController.receipt` (`NativeFormInvoke:53`); `SubmitLabByFormController.TEST_NAME_PATTERN`
  (`CreateLabTest.jsp:31,145`); `ViewLabValuesGraphController.MEDICATIONS_ALLOWED` (`labValuesGraph.jsp:74`). The text `resources/cds-export/source-catalogue.json:1481,1495` names two form controllers.
- **State of one request in fields, more than plain setters:** `ManageInboxhub.query`, `BpmhFormRetrieve.bpmhFormHandler` (:75), `AddEForm.followOnStep` (:193), `FrmForm.values` and `_dateFormat`, four lists of `FrmSelect`, `settings`
  of the embedded laboratory documents. Meant for all requests: only the claims of the fax.
- **The check stays in the handler, sign-in is declared.** These keep it when they are divided, because their pages read the refusal: `StoredDocumentPageMutation:89-93`
  (`js/documentMutation.js` unlocks only after its JSON), `DmsInboxManage.updateDocStatusInQueue:939-996`, `ManageDocument.documentUpdateAjax:347` and `removeLinkFromDocument:667`, `ConfigureFax:631-683` (three operations with 200 and `success:false`). All others show the HTML page 403.
- **Computed answers:** `transactionType` as the name of the answer in the fax; eight names of `FrmRecordHelp:98-116` (dead). Computed message keys: `AddEForm:241,263`,
  `FrmForm:530`.

## 5. Duplicate addresses, addresses nothing reaches

**Addresses that go** (404 afterwards; the first one keeps a single value). The other 18 are not frozen; searched in the ten other repositories of the project and in the public eForms: no caller. #7034 asks for a reason for each.

| address | what it did without the parameter | where the work is done now |
|---|---|---|
| `/documentManager/ManageDocument` | update with `documentId`, otherwise "Invalid request" | 15 addresses; stays for GET `method=display` alone |
| `/documentManager/inboxManage` | empty page | seven `/documentManager/InboxManage…` |
| `/documentManager/addEditDocument` | edit page with "upload error" | `UploadInboxDocument`, `addDocument`, `updateDocument` |
| `/documentManager/addEditHtml` | always 403 | `addHtmlDocument`, `updateHtmlDocument` (`addLink` stays) |
| `/documentManager/SplitDocument` | always 400 | `SplitDocumentPages`, `RotateDocument`, `RemoveFirstDocumentPage` |
| `/previewDocs` | consultation picker | three `/choose…Attachments`, six `/preview…` |
| `/fax/faxAction` | POST cancels a fax, GET 405 | six `/fax/…` |
| `/admin/ManageFaxes` | the same code: cancels | seven `/admin/ManageFaxes…` |
| `/admin/ManageFax` | empty page | `ConfigureFax`, `TestFaxConnection`, `RestartFaxScheduler`, `FaxSchedulerStatus`, `PendingIncomingFaxes` |
| `/admin/ForwardingRules` (gone) | copy of the page `/admin/labForwardingRules`, to which the menu leads | that page and three `/admin/ForwardingRules…` |
| `/form/formname` | stores the form, then shows an error | `SaveForm`, `SaveFormAndClose`, `SaveFormAndPrint` |
| `/form/BCAR2020` | page 1, same as `/form/formBCAR2020pg1` | `BCAR2020Save`, `BCAR2020SaveAndExit`, `BCAR2020Print` |
| `/form/select` | the panel `/form/setupSelect` again | `ShowForms`, `HideForms`, `MoveFormsUp`, `MoveFormsDown` |
| `/oscarMDS/SubmitLab` | empty page of `/oscarMDS/ViewCreateLab` | `SaveManualLab` |
| `/email/emailSendAction` (gone in the unfinished patch) | sends the e-mail | `SendEmail`, `CancelEmail` |
| `/eform/manageEForm` | exports | `exportEForm`, `importEForm` |
| `/lab/CA/ALL/Forward` (gone) | alias of `/oscarMDS/ReportReassign`; named only by a form nobody sends (`labDisplay.jsp:1624-1641`, goes too) | the other four names |
| `/documentManager/ViewAddDocument` | part of a page (`addDocument.jsp`) | `documentReport.jsp:492` includes it; `/documentManager/ViewDocumentReport?mode=add` opens it |
| `/eform/eFormAttachmentForm` | always 501, stores nothing | nothing; `UploadEFormAttachmentController` goes. #7034 (record 6998908402): "not a working uploader"; the services for attachments stay |

- **Nothing reaches it, stays, for #7034:** `/form/AddRHWorkFlow` (only `FormViewRoutes:51`), `/eform/efmpatientformlistsingle` (only itself and `RemEFormController:88`), seven old form pages without a row in the list of forms
  (`formInternetAccess`, `formSatisfactionScale`, `formSelfAssessment`, `formCounseling`, `formInvoice`, `formcounsellorassessment`, `formreceptionassessment`; a clinic's own row may name them).
- **Looks like a pair, both are used:** `ViewSelectProvider`/`…AltView`, `ViewCreateLab`/`ViewCreateLabTest`, `ViewSearch`/`ViewPatientSearch`, `forwardname`/`forwardshortcutname`, `DocumentRefile`/`ManageDocumentRefile`.
  `/oscarMDS/ViewSearch` (named in #7034) is linked from `oscarMDS/Index.jsp:125` and `lab/DemographicLab.jsp:240`; `/lab/CA/BC/ViewIndex` from the menu; `/oscarMDS/SendMRP` from `MultiPageDocDisplay.jsp:337`.

## 6. Defects

**To repair in the code phase**, each with a test. All read, not run: the test comes first.
- **Reported before** (the commit names the issue):
  - MED1-D09-05 (high), #6926: done with the forwarding rules. A clinic that already has a rule without a receiver keeps failing at `ProviderInboxRoutingDaoImpl:166` (found, not changed).
  - W3B-D10-08 (high), #6927: `incomingDocs.jsp:1327-1329` takes the first letter of an empty part of a name: 500 in the fast mode as soon as one provider has two blanks in his name.
  - MED1-D10-03, #6927: `AddEditDocument` never sets `completedForm` (`addDocument.jsp:106`, `editDocument.jsp:110`): after a refusal everything typed is lost.
  - MED1-D10-02, #6927: `addedithtmldocument.jsp:299-308` adds a type "null" after "Cancel"; the message key of `AddEditHtml:150` is not the one of `addedithtmldocument.jsp:457`; a refused change comes back as a new document.
- **Documents.** `documentReport.jsp:492` includes `addDocument.jsp`, which answers a user without `_edoc:w` with `sendRedirect` (:36-43): the CSRF filter then throws the whole page away, so somebody with `_edoc:r` alone sees an empty
  page instead of the list. Include it only with the right. Redirects to the unresolved text `${ pageContext.request.contextPath }`: `addDocument.jsp:38`, `documentReport.jsp:38,40,82`.
- `ManageDocument`: missing or unreadable `doc_no`, `page`, `curPage` end in 500 (:1050, :1174, :1265): 400. A failure while showing is swallowed: blank page (:1271-1275) or a broken file with type and length (:2246-2262). The number of
  a note in the log (:880); log lines with three places and two values (:274, :327).
- `AddEditDocument`: a new document is stored (:562), then a missing role "doctor" ends in a null pointer (:606-607): the page says "not added" although it is there; `appointmentNo` is read as a number (:505) before it is checked (:551).
  `uploadInput.jsp` (#3572). `documentUploader.jsp:188-193` ignores the answer when a choice is stored. `ManageInboxhub:262,268` logs a missing page number as an error.
- **Fax.** Missing or unknown `transactionType`: 500 (`FaxController:155,844`; :1393-1395 can never run): 400. `configureFax.js:173-182` reports a restart although the answer says `success:false`; :81 asks for the status although
  that part of the page is hidden (`configureFax.jsp:232`). The reason of a refused cancel is shown already (`manageFaxes.js:238`); only the test that `main` has for it is missing (`fax-cancel-message`): write it. `docs/testing/release-2026.08-main-changes.json` itself is not touched.
- **E-mail.** Done in the unfinished patch: opening an e-mail again shows a message in its window for 400, 404 and 409, cancelling has an answer of its own.
- **Forms.** `FrmFormController:317-321`: a missing field ends in 500. `FrmBCAR2020Controller:123-129,146-147`: missing numbers or an unknown page: 500 (122 recorded
  requests): 400. `formGrowth0_36.jsp:144-152`, `formGrowthChart.jsp:183-191`: "Save and exit" does not set `exit`, so after a cancelled "Save" it saves and stays open: gone with the action per button.
  `formScripts.js:31-42`, `formDischargeSummary.jsp:132-144` call `submit()` on a form whose field is named `submit` (error in the browser, nothing printed); `../form/createpdf` and `../provider/notice.htm`
  lead outside the application, because all 20 pages with that script have `<base href="<context>/">`.
  `formDischargeSummaryPrint.jsp:121-160`: script without a form, goes.
- **eForms.** `AddEForm:513,601,608` answers 500, 400, 403 with `efmshowform_data.jsp`, which needs a stored form and shows "No Such Form in Database" for a new one (its own comment :457-458 says so): `answerPlainText`, as beside it.
  `fieldnoteselect.jsp:47-50`: "unselect" also stores the ticked boxes: gone with the address. `fieldnotereportdetail.jsp:96`: typing error "Ccommunicator".
- **Laboratory.** `SubmitLabByForm:154,159,209`: an unreadable date ends in an error page and everything typed is lost: show the page again with its message. `PrintLabs:99-137`: a failure after the headers sends a page as an attached
  file: build the content first. The other laboratory defects of this list are done.
- **Functions of `documentsInQueues.jsp` without a caller** that name these addresses go: :197-212, :822-851, :2233-2260.
- **Known from the recordings:** `HtmlUpload` loses the subject and hides its messages; a literal `{0}` in the message of a failed upload; a multipart eForm seems to store every value twice (prove it first); `functionId` and
  `functionid` are posted together: bind the first only and stop posting the second; the fax uses the request text `transactionType` as the name of the answer (use a closed list); an unknown operation answered a blank 200;
  two message keys without a text in `AddEditDocument:522,528,779,785` (already removed on the base, check).

**Marks for analysers** move with their lines: `lab/ca/all/pageUtil/LabUpload:330,370` (#3413),
  `FrmForm:757`, the lines with `NOSONAR` in `ManageDocument`, `Frm`, `PrintPDF` and `FormForwardNamed`.

## 7. What was not looked at

- Everything here was read, nothing was run. Lines of tests and scripts in the column `callers` of the table were found by a program and not looked at one by one.
- The packages `carlos-forms` and `carlos-forms-rourke` only for names and addresses; installed eForms only through a list of the addresses they use and the public collection. Which clinics keep bookmarks to the 19 addresses is unknown.
