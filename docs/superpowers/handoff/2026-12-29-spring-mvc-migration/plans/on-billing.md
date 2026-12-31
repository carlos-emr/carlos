# Ontario billing (`on-billing`): plan

What is finished and what is a draft: the notes `on-billing.md`. The rows: `on-billing-operations.tsv` (118 operations: old address, parameter, code, new address, methods, right, rule of the firewall, callers).
Line numbers are those of the Struts-to-Spring state before the split; where one does not fit any more, search for the name.

114 classes, 37 addresses with a request value that could be an operation. 16 of them get 37 new addresses beside the old ones; 35 values are data, 9 are dead.
Short paths: `web/` = `billings/ca/on/web/`, `on/` = `billings/ca/on/`, `carlos/` = the package root, `ON/` = `src/main/webapp/WEB-INF/jsp/billing/CA/ON/`, `jsp/`, `js/`.
"Recorded" = the recorded answers of the Ontario server show it; without that word it is from reading.
Binding: `docs/billing-ontario-module.md` (layers, POST for writes, GET and POST for reading pages, `billRegion=ON` on every Ontario link).

## 1. Decisions

1. **Addresses.** The six copies `/billing/DbManageBillingform*` (package `billing/web`) and the five aliases (section 5) go after their callers have moved; each is listed with what it did, who used it, what does it now and the
   risk. Everything else stays, also what nothing reaches (section 5): it gets its declared right and method like the rest and is listed for issue #7034.
2. **The plain save takes the old address** where the name says save or update and a request without the parameter only failed: `BillingONSave`, `BillingShortcutPg2Save`, `inr/DbUpdateINRbilling`, `BillingCodeUpdate`.
   Only the variants get new addresses.
3. **Functions without a page** ("Add Batch Billing", "Add INR", flu billing) and the deletion of a payment keep their POST addresses, get no button, and are findings for the maintainers. Without "Add Batch Billing" the batch
   list stays empty for ever; the texts of the missing pages are still in the message files.
4. **British Columbia twin** of the address editor: the shared code is in `BillingThirdPartyService` and an assembler (done).
5. `BillingONCorrection` stays GET: after the alias has gone, only links and a GET form open it. `billing?billRegion=on` in lower case: accept both cases and amend rule 3 of section 4 of the module document.
   "Back to Edit" of the review page posts the bill text to `/billing/CA/ON/billingView`, so firewall rules 1099 and 1134 must name that address as well. Each with an entry in the list of differences.
6. **Rights stay exactly as they are**, also where they look uneven. Refusal texts take the `Locale` argument of the handler.
7. The defects of section 6 are repaired with the class they lie in, each with a test and an entry in the list of differences, except the ones marked "found, not changed".
8. **A controller is a feature.** An operation goes into the controller of its feature, not into a one-page class beside it; a controller above about 600 lines or 15 handlers is divided; queries, rules and files belong to a
   service. No controller calls another. Two writes that belong together stand in one `@Transactional` method of a service.

## 2. The classes that choose an operation

Finished: BillingOnPayments (patch 2; two generated tables missing), AddEditServiceCode, ViewBillingOnEditPrivateCode, ViewBillingOnFavourite, OnThirdPartyAddressEdit, ViewOnThirdPartyBillingAddressSearch. Draft: BatchBill (patch 3).

- **BillingOnPayments** (`method`, own enum, unknown values list the payments): list, save (JSON), delete, view. Shared: `buildPaymentsViewModel`, `recordPayment`, `inTransaction`,
  `writeJsonResponse`, `writeRejectionJson`, `setPaymentAmounts`, `parseStrictAmount`. Four handlers in one class. `viewPayment` (JSON) is dead.
- **BatchBill** (`method`, own enum; ticked rows together with an unknown `method` bill as well): list, generate, remove, add. Shared: `showRefusedBatch`, `showRowFailures`,
  `parseBatchBillRow`, `rowsAt`, `alreadyBilledMessage`. `add` writes through a DAO in the controller: into `BatchBillingRemovalService`'s neighbour service. `headerCreationService` is unused.
- **BillingOnCorrection / UpdateBillingOnCorrection:** the first has one operation. In the second `BillingCorrectionService.updateInvoice` (:258) returns the name of the answer
  (`loadOnly`, `submitClose`, `closeReload`, `adminReload`) and reads `submit` and `adminSubmit` itself (:406-411). The service returns what happened, two handlers over one private method answer.
- **AddEditServiceCode, ViewBillingOnEditPrivateCode, ViewBillingOnFavourite, OnThirdPartyAddressEdit:** one family. First a search, then a hidden `action` = `edit`+key, `add`+key or
  `search`, and `submit`/`submitFrm`. The choice lies in the service: `ServiceCodePersister.saveOrAdd` (:289), `saveOrDeletePrivateCode` (:148), `BillingOnLookupService.saveOrDeleteFavourite`
  (:790), and in `OnThirdPartyAddressEditController` (:104-136). Each gets the methods search, save, add (and delete); the page writes the address into the button by its state; the key stays as
  a plain field `searchedCode`/`searchedName`, because the server compares it with the text field. The four view models lose `action`/`action2`.
- **ManageCss** (`method`): show, save, delete. The form values are fields of the class (:208-216); a record. Save and delete answer the page themselves (message, kept input): stays so.
- **ViewBillingOhipSimulation** (`submit=Create Report`): the assembler chooses (:119), the controller writes the audit line (:87-92). Two handlers, two assembler methods.
- **BillingOnSave** (`billingAction`): four saves share one transaction, one guard scope (`BILLING_ON_SAVE`, bound to the patient) and differ only in the answer (`routeSavedBill`). One private
  method, four handlers. `BillingClaimSubmissionService` reads `billingAction` and `submit` itself (:75, :364-366, :472-490, :708-713): it gets an enum argument, the `submit` branch goes.
- **BillingShortcutPg2Save** (`button`, `submit`, `addition`): `BillingShortcutPg2Service.assemble` calculates and saves in one method (`shouldSave` :327, `postSaveAction` :232). Divide into
  `review` (writes nothing, new page address `billingShortcutPg2View`) and `save`. Page 2 repeats every field of page 1, so the new code must not look at `submit` or `addition` at all.
- **InrBillingRecordUpdate** (`inraction`): update and delete; the check of the codes (:119-158) belongs to update only.
- **BillingCodeUpdate, BillingDiagUpdate** (`update`): the code sits in the text of the button (last five characters; for diagnoses the last word of a translated text). The button becomes
  `name="code" value="250"`. `BillingCodeConfirm` (hands codes to the opening window) becomes a handler and a page of its own.
- **OnMohFiles** (presence of `download`, `mohFile`, `unzipfile`): list, download, archive, unzip. Unpacking moves from `OnMohFilesViewModelAssembler.extractArchive` (:147) to
  `OnMohFileTransferService`. Archive and unzip answer with a redirect, as the messages are in the session already.
- **BillingDocumentErrorReportUpload** (presence of `filename`): upload (stores the file, then reads it) and open (reads a stored one); shared `getData` for the kinds B, E, F, L, R, X.
  Report L is "outside": a forward to `billingLreport` with the request attribute `filename`.
- **ManageBillingLocation** (`submit=Delete`): show, delete (then redirect).
- **One address, two handlers by HTTP method:** `/admin/GstControl` (show/save), `benefitScheduleUpload` (GET is only the redirect of old bookmarks), `ViewGenRA` (GET list; POST list or, with the
  request attribute `documentBean` of `DocumentUploadServlet`, import with `_billing w`; the property names one address for both).
- **Only data, nothing to divide:** `/billing` (router), ViewSearchRefDoc, ViewOnThirdPartyBillingAddressSearch, ManageBillingForm, ManageBillingFormAdd/Service, ViewBillingCalendarPopup,
  the three report pages (`reportAction` = kind of report), ViewBillingReportCenter, BillingOnPayment, BillingResearchCodeUpdate, ScheduleOfBenefitsUpdate, FluBillingAdd.
  Also data, without rows: `providers=all`, `proNo=all`, `id`/`type` of EditBillingPaymentType, and button names nobody reads (`submit=Generate`, `Submit=Create Report` and the like).

Order: batch → save and review → hospital bill → correction → files → rest (nothing shared between these groups).

**Where the operations go.** The one-page classes of the module are being joined into controllers by hand, in a separate piece of work. These classes of the list above join them (new controller and handler):

| class | goes to |
|---|---|
| BillingOnSave | `BillingEntryController.save` (done) |
| BillingShortcutPg2Save | `HospitalBillController` (done) |
| BillingCorrection, UpdateBillingOnCorrection | `BillingCorrectionController` (done) |
| BillingCorrectionReview, -Valid, -Submit | `BillingCorrectionReviewController`: the older correction, which writes other tables (done) |
| BillingCodeUpdate, BillingDiagUpdate, BillingResearchCodeUpdate | `BillingOnCodeSearchController.updateServiceCodes`, `.updateDiagnoses`, … |
| ViewBillingOhipSimulation | `OhipClaimFileController.showSimulation` |
| ViewGenRa | `RemittanceAdviceController.showOldReport` |
| ViewBenefitScheduleUpload, ScheduleOfBenefitsUpdate | `ScheduleOfBenefitsUploadController` |
| InrBillingRecordUpdate | `InrBillingController.update`, `.delete` |
| ManageBillingForm, -Add, -Service | `ServiceCodeFormController.show`, `.add`, `.saveServices` |

Still to decide: billing locations, CSS styles, files of the Ministry, the report pages, ViewSearchRefDoc, BillingOnPayment, FluBillingAdd, the upload of error reports, the calendar window, the router `/billing`.
The joined controllers are `BillingEntryController`, `BillingHistoryController`, `InvoiceStatusController`, `ThirdPartyInvoiceController`, `BillingOnCodeSearchController`, `OhipClaimFileController`,
`RemittanceAdviceController`, `BillingClipboardController`, `MinistryFileUploadController`, `InrBillingController`, `PaymentTypeController`, `ServiceCodeFormController`, `EndYearStatementController`, `GstController`.

**New addresses that are still to come:** `/admin/manageCSSStyles{Save,Delete}`; below `/billing/CA/ON/`: `BatchBill{Generate,Remove,Add}`, `BillingCodeConfirm`, `BillingONSaveAddAnother`, `BillingONSavePrint`,
`BillingONSettlePrint`, `BillingShortcutPg2SaveAndBack`, `billingShortcutPg2View`, `MOHFiles{Archive,Download,Unzip}`, `ManageBillingLocationDelete`, `UpdateBillingONCorrectionCorrectAnother`,
`ViewBillingOHIPsimulationReport`, `inr/DbDeleteINRbilling`; `/oscarBilling/DocumentErrorReportOpen`.

## 3. Pages and scripts that build an address or a parameter from parts

| where | what it does | what I do |
|---|---|---|
| `ON/billingONReview.jsp:299,305,619-626,728-736` | five buttons set the hidden `billingAction` by script; the page echoes a field named `submit`, so `form.submit` is hidden | `formaction` on each button; Back to Edit stays the first one (Enter) |
| `ON/addEditServiceCode.jsp:154-158,284,289` | sets the hidden `action`, then submits | address on the button; `setAttribute('action', …)` for the choice of an entry |
| `ON/billingONfavourite.jsp:102,134,212-214` | two values named `submit` in one form, the first one wins | `formaction`, no field named `submit` |
| `ON/billingONCorrection.jsp:854,857` | press `getElementsByName("submit")[1]` | give the Save button an id |
| `ON/billingONCorrection.jsp:306,356` | `admin`, `adminSubmit` count by presence (`jsp/administration/leftNav.jspf:205` sends `?admin`) | stay fields; one name `admin`, value `true` |
| `ON/billingONCorrection.jsp:946` | relative address `billingON3rdPayments?method=listPayments&…` | without `method`, with the context path |
| `ON/billingON3rdPayments.jsp:70,86-91,125-130,205-206` | window address with `method=viewPayment_ext`; the form with a hidden `method=savePayment`, sent by script (twice) | addresses `…View`, `…Save`, without `method` |
| `ON/batchBilling.jsp:52-64,91,142,143` | `askFirst(method)` fills the hidden `method`; action `BatchBill` without directory | form action `…Generate`, `formaction` for remove, full addresses |
| `jsp/admin/manageCSSStyles.jsp:235,300` | hidden `method`, script writes `delete` | `formaction` |
| `ON/onSearch3rdBillAddr.jsp:49,168,173` | sets `submit.value`; the paging builds the address with the keyword in it | form of the page of British Columbia (`jsp/billing/CA/BC/onSearch3rdBillAddr.jsp:261-278`) |
| `ON/searchRefDoc.jsp:123` | removes `keyword` and `submit` from `location.href` | a plain link to the address with the other values |
| `ON/manageBillingform.jsp:68,96,133,148` | one form sent to four addresses by script | stays; only read again when names change |
| `ON/manageBillingform_service.jspf:33`, `ON/manageBillingform_dx.jspf:32`, `ON/manageBillingform_premium.jspf:37,56`, `ON/manageBillingLocation.jsp:118` | address without directory (this is why a search does not find the caller) | full addresses |
| `js/billing-on-moh-files.js:84,97-145` | sets the form to the upload servlet (P, S), `billingLreport` (L) or `DocumentErrorReportUpload` (others) | the last one becomes `DocumentErrorReportOpen` |
| `ON/billingONUpload.jsp:70-100` | the same choice for an upload | stays |
| `ON/billingON.jsp:138,526,534` | the page calls itself through `/billing` + text | stays (`billRegion=ON`, documented) |
| `ON/billingON.jsp:373,380,388,395,753,756` | windows with `billingContextPath +` | only :380 (keyword) |
| `on/assembler/BillingInrReportViewModelAssembler.java:116-117` | two generators chosen by the property `isNewONbilling` | stays |
| `on/assembler/BillingOnNewReportViewModelAssembler.java:294,389,401` | links to the alias `ViewBillingCorrection` and to `ViewBillingOB2` | `BillingONCorrection`; drop the leftover `dboperation`, `hotclick` |
| `on/service/OhipClaimFileService.java:563,595` | links inside the generated report | stay (address unchanged) |
| `on/service/BillingShortcutPg2Service.java:904-930` | address of page 1 for the next bill | stays |
| `ON/billingONMRI.jsp:87,239`, `ON/onGenRA.jsp:184-204`, `ON/billingONHistory.jsp:72-73` | `carlosPostForm`/form action by script | stay; `dboperation: 'delete_bill'` goes |
| `jsp/admin/admin.jsp:377`, `jsp/administration/leftNav.jspf:240`, `ON/onGenRAsettle.jsp:45`, `ON/onGenRAsettle35.jsp:44` | property `RA_FORWORD` | done: they name `/billing/CA/ON/ViewGenRA`, and the property is not read any more |

Shared with pages of other modules: the window `ViewSearchRefDoc` is opened by `jsp/form/formConsultant.jsp:440` (sends `submit=Search`), `js/demographic/record-navigation.js:235`,
`js/demographic/registration.js:180`, `jsp/demographic/demographiceditdemographic.js.jsp:224`; `ViewBillingDigSearch` by `js/providerPreferences.js:207`, `jsp/provider/providerDefaultDxCode.jsp:56`,
`jsp/provider/UserPreferences.jsp:99`. Nothing changes for them except the unencoded keyword.

**Browser checks that find a button by name and value, or wait for an address** and must follow: `billing-on-7154-claims` (:267,619,822,873,881,1307,1321,1333), `-7154-setup` (:341,873),
`-7154-remittance` (:23,116,309,316), `billing-on-admin-config` (:189-208,243-283,346,374-376,434-438,475,497-499), `billing-on-gst-css-benefit` (:191-318), `billing-service-code-admin`,
`billing-on-moh-files` (:29,33,39), `gap-billing-moh-return-files` (:94), `billing-on-ra-import` (:277,306), `direct-response-contract` (:173,174,209,419), `translated-button-values` (:112-129),
`billing-on-submit` (:307,360). They wait for `BillingONSave` also after Back to Edit, print and add another: `gap-billing-bill-form-validations` (:74,95,104,119,151),
`gap-billing-private-bill-save-actions` (:31,65,87,118,145), `billing-review-failed-calculation` (:45); for `SAVE_ROUTE` after Back to Edit: `billing-on-hospital-shortcut`, `billing-on-issue-7141`.
Script tests that read page text: `scripts/billing-review-settle-print.test.js:11-29` (asserts `billingAction`: rewrite for `formaction`), `scripts/admin-fragment-navigation.test.js` (`billingOHIPsimulation.jsp`).
The recorded story presses "Save & Print Invoice" without running the script, so it recorded the plain save; with `formaction` the same step reaches the print save: an expected difference.

**Documents and lists that name a divided address:** `docs/billing-ontario-module.md:625-628` (`billingAction`), `docs/form-submission-guard.md:146-150,177`, Javadoc of
`carlos/utility/FormSubmissionGuard.java:97,100`, `scripts/lib/mutation-families.js:337`, `scripts/lib/authz-read-routes.js:369,373,383` (the aliases of section 5),
`docs/ui-tests/playwright-coverage-plan-2026.08.md`. `HttpMethodGuardFilter` stays as it is; while it exists it answers 405 to a GET of
`AddEditServiceCodeSearch` and `…Entry` (rule for names that begin with "add"; `src/main/webapp/WEB-INF/web.xml:289` excepts the old address only). The page posts them, so nobody meets this.
The diagnosis box of the review page (`ON/billingONReview.jsp:835,896-899`, `forwardTo=codeList`) belongs to the table of `demographic`; the two modules change the same page.

**Firewall** (`debian/assets/modsecurity/REQUEST-900-EXCLUSION-RULES-BEFORE-CRS.conf`). Rules 1181 and 1099 name the four service code addresses (done). Still to come, checked against the real engine:
rule 1134 `…/(?:BillingONSave|BillingONSaveAddAnother|BillingONSavePrint|BillingONSettlePrint)(?:[;?]|$)`, rule 1135 `…/(?:UpdateBillingONCorrection|UpdateBillingONCorrectionCorrectAnother)(?:[;?]|$)`, both lists also in rule 1099
(names only, no groups), and `billingView` for the POST of "Back to Edit" in 1099 and 1134. `ViewBillingONDisplay` (1099, 1136) stays. The same names stand in `ClinicalProseWafExclusionRegressionTest` and
`scripts/waf/check-clinical-policy.py` (list of routes); `scripts/waf-exclusion-routes.test.js` compares them. The payments and batch addresses stand in no rule.

## 4. What the programs cannot do

- **Uploads:** `web/BillingDocumentErrorReportUploadController.java:605-609` (`UploadReceiver`, `filename`), `web/ScheduleOfBenefitsUploadController.java:182-191` (file and four form values).
- **A field shared between requests:** `reportXIsGenerated` (`web/BillingDocumentErrorReportUploadController.java:503`, read :371, written :547,550) becomes a return value before the class is a singleton:
  it is never set back to true, so after one bad X file every later X report would count as failed until the next start.
- **Request and response as fields** (initialised from `CurrentRequest`): BatchBill, BillingOnPayments, DisplayInvoiceLogo, ManageBillingFormAdd/BillTypeSave/Delete/Diag/Premium/PremiumDelete/Service,
  ManageBillingLocationSave, ManageCss, the six `billing/web/DbManageBillingform*`.
- **Form values as fields:** SearchEndYearStatement (:122-130), DemoSearchEndYearStatement (:102-104), PrintEndYearStatementPdf (:136-166; the three `statement…` values are results → locals), GstControl
  (`gstPercent` :113), ManageCss (:208-216).
- **View models as fields with getters:** ViewBillingOn, ViewBillingOnDisplay, ViewBillingOnNewReport, ViewBillingOnReview, ViewBillingOnStatus, ViewBillingShortcutPg1View, ViewOnGenRaSummary → locals and `Model`.
- **Controllers used by other classes:** `OnThirdPartyAddressEditController.assembleViewModel` (static; `carlos/billings/ca/bc/pageUtil/OnAddEdit3rdAddrController.java:89`),
  `ViewBillingOnHistoryController.auditPatientNumber` and `auditHistoryRead` (static; BillingOnPayments, BillingOnSave, ViewBillingOnHistorySpecialist), `BillingDeleteWithBillNoController.deleteBillingByBillNo`
  (static; `web/BillingOnSaveController.java:232`), `BillingDocumentErrorReportUploadController.saveFile` (static, only its own test). The first three move into services, `saveFile` becomes private.
- **Public methods "for the JSP fallback" that no page calls any more:** `assembleViewModel` in ViewSearchRefDoc (:94), ViewOnThirdPartyBillingAddressSearch (:101), OnThirdPartyAddressEdit (:97);
  `BillingOnPaymentsController.buildPaymentsViewModel` (:304,324). They become assemblers (module document: one per page).
- **Base class with hooks:** `ViewBillingOBECEAController` extends `BaseProviderViewGateController` (object `_admin.billing`, level `w`) → declared right.
- **Services that take the request and answer it:** `BillingThirdPartyService.saveAddressForm(request, response, …)` (:160, phone refusals), `BillingCorrectionService.updateInvoice` (:258),
  `BillingShortcutPg2Service`, `BillingClaimSubmissionService`. They stay as they are except for the operation (section 2). `FavouriteMutationRequest` carries the raw parameters as a map → form class.
- **Names with a changing part** (`request.getParameter`, no form class): `BillingCodeUpdate` (`<code>`, `code_<code>`), `BillingDigUpdate` (`desc_<code>`), `BillingResearchCodeUpdate` (`code_*`),
  `BillingCorrectionValid` (`servicecode*`, `xml_*`), `DbManageBillingformPremiumDelete` (every name that contains "service"), the claim lines of the billing form.
- **Request attributes between controllers:** benefitScheduleUpload → benefitScheduleChange (replaced by a call of `FeeScheduleImportService.applyAll`), `src/main/java/io/github/carlos_emr/DocumentUploadServlet.java:226-230` → ViewGenRA
  (`documentBean`), DocumentErrorReportUpload → billingLreport (`filename`), ViewGenReport → ViewGenGroupReport → ViewBillingONMRI (`skippedProviders`). The last three stay forwards.
- **Targets of a forward keep the method of the request**, so they need GET and POST: `billingView`, `billingShortcutPg1View`, `billingLreport`, `ViewBillingONMRI`, `ViewBillingONNewReport`,
  `ViewBillingONStatus`, `ViewOnGenRA`, `BillingONCorrection`, `billingON3rdPayments`, `ViewBillingOHIPsimulation`; `ViewGenRADesc` (from `ApplyPractitionerPremium`, British Columbia) stays POST.
- **Session attribute for a servlet:** `ohipdownload`, read by `OscarDownload`: gone, the download has the address `OhipFileDownload`.
- **Writes by DAO in a controller** (against the layer rule; into the service that exists): CreatePaymentType, UpdatePaymentType, RemovePaymentType, BillingDeleteNoAppt, BillingDeleteWithoutNo,
  BillingDeleteWithBillNo, ViewInrBillingGeneration (also writes `<script>self.close()` itself), ViewOnInrBillingGeneration, BatchBill `add`.
- **JSON written by hand:** the three payment-type controllers and the three `…Ajax` controllers. **Unused collaborators:** `demographicCustDao` (:91) and `errorReportService` (:94) of the report upload.
- **Classes in `web/` that are no controllers and stay:** BillingRequestGuards (goes with the last hand-made 405; BC uses it too), BillingCodeStyleValidator, CommittedBillingView, OntarioBillingFailures,
  PatientEndYearStatements. `CommittedBillingView.render` returns result names → page names.
- **Views with a query string** (`billingONCorrection.jsp?billing_no=` for `closeReload`, `adminReload`): plain page name, the value through the model.

## 5. Duplicate addresses and addresses nothing reaches

**Aliases (a class that only forwards): move the callers, remove the alias.**

| alias | target | callers to move |
|---|---|---|
| `ViewBillingCorrection` | `BillingONCorrection` | `jsp/admin/admin.jsp:360`, `jsp/administration/leftNav.jspf:205`, `ON/billingCorrectionSubmit.jsp:68`, `on/assembler/BillingOnNewReportViewModelAssembler.java:294` |
| `ViewBillStatus` | `ViewBillingONStatus` | `jsp/admin/admin.jsp:386`, `jsp/administration/leftNav.jspf:245`, `AdministrationBillingMenuIntegrationTest:54`, eight browser checks, `scripts/lib/authz-read-routes.js` |
| `ViewBillingONReport` | `ViewBillingONNewReport` | `ON/billingONNewReport.jsp:128` (its own form) |
| `ViewBillingOHIPreport` | `ViewBillingONMRI` | `jsp/admin/admin.jsp:356`, `jsp/administration/leftNav.jspf:201`, forwards of ViewGenReport and ViewGenGroupReport |
| `ViewBillingON3rdPayments` | `billingON3rdPayments` | none (gone already) |

Not frozen and in no firewall rule. If bookmarks matter: `LegacyPageRedirectFilter` names no billing page, so nothing outside is known to use them.

**Copies, to be removed:** the six `/billing/DbManageBillingform{Add,Delete,Dx,Premium,PremiumDelete,Service}` (package `billing/web`). The forms name the address without a directory and stand on
`/billing/CA/ON/ManageBillingform`, so they reach the CA/ON classes. No caller in pages, scripts, documents or the other repositories.
`BillingFormServiceCodeInput` in the same package is used by the CA/ON class and stays.

**Reached by nothing** (searched: pages, scripts, classes, message files, browser checks, documents; `*` = already in "Routes with no UI entry" of the release coverage document):

- `Add3rdPartyPayment`*, `ViewGenReport`*, `ViewGenGroupReport`* (only from ViewGenReport), `inr/DbINRbilling`*, `specialtyBilling/fluBilling/DbAddFluBilling`*.
- `ViewGenRASummary`*, `ViewGenRASummaryDetail`*: only their own two pages point to each other. The remittance list opens `ViewOnGenRASummary`.
- `BillingEditWithApptNo`*: only `jsp/provider/appointmentprovideradminday.jsp:2351`, behind `caisiBillingPreferenceNotDelete != null`, which is set to null at :270 and never again. It answered 500 to
  every POST (recorded): `ON/billingEditWithApptNo.jsp:65` reads `mReview`, but the getter `getMReview()` (`on/viewmodel/BillingEditWithApptNoViewModel.java:157`) makes a property `MReview`.
- `ViewBillingOBECEA`*: the menu entry is a comment (`jsp/admin/admin.jsp:379`); its page is still the error page of the report upload.
- New: `ViewGenSimulation` (dry run into an attribute no page reads); `BillingCorrectionValid` (nothing posts to it), `BillingCorrectionReview` (always an empty model), `BillingCorrectionSubmit` (only the form
  of that page; writes the old `billing` table without a version check); `ViewBillingResearchCodeSearch` with `BillingResearchCodeUpdate`; `ViewBillingOB2` (linked from the report kinds paid and unpaid,
  which no page offers); the address `BillingDeleteWithBillNo` (its static method is used by the save).
- Switched off by a property, not dead: `moveMOHFiles` (`moh_file_management_enabled`), `ViewInrGenINRbilling` (`isNewONbilling` not `true`).
- Not dead although it looks so: `billingShortcutPg1View` (`jsp/demographic/edit.jsp:378`), `ViewBillingClipboard` (`ON/genRADesc.jsp:54`), `ViewPrintBillingClipboard` (`ON/billingClipboard.jsp:86`).

## 6. Defects

Each with a test and an entry in the list of differences. D18, D22, D26 and #7101 are registered, the others are new.

**First: a bill that cannot be saved.** D18 is still open in the new version (recorded on both): `ON/billingONReview.jsp:880-911` shows two boxes with diagnoses, and `:902` includes the file
`jsp/oscarResearch/oscarDxResearch/quickCodeList.jsp`, which redirects without the right `_dxresearch` (:44) and so drops the whole review page: 200 with 0 bytes. The shipped roles receptionist, locum
and psychiatrist have `_billing` but not `_dxresearch`, and `DX_QUICK_LIST_BILLING_REVIEW=yes` is the default (`src/main/resources/carlos.properties:664`). Right: both boxes only with `_dxresearch r`
(`security:oscarSec`; the page does not declare that taglib yet). The first box (`:886`) leaves a refusal notice in the page (D65); the same condition cures it.

**Wrong result**
- Done with the finished pages: translated buttons of the service codes, paging of the address search, refusals of the private codes.
- `web/InrBillingRecordUpdateController.java:119-158`: a delete is refused when the service or diagnostic code of the record is no longer valid (recorded). A delete needs only the number.
- `web/BillingCodeUpdateController`: "Successful Addition of a billing Record." although nothing was written (recorded); a code is cut to its last five characters. `ON/billingDigUpdate.jsp:60` titles a
  change "ADD A BILLING RECORD".
- `ON/billingON.jsp:380`, `jsp/form/formConsultant.jsp:440`: keyword without `encodeURIComponent`: a name with `&`, `#` or `+` is searched wrongly.
- `BillingDocumentErrorReportUploadController` (kind X) puts the record picture URL-encoded into the message, `ON/billingEAreport.jsp:230-234` prints it: plus signs and %XX instead of the text (read, not run).
- `ON/billingEditWithApptNo.jsp:51,65` (section 5): if the page is to stay, `mReview` → `MReview`, and the form posts to `/billing` without the context path and without `billRegion`.

**500 today, right is 400 (recorded, D22):** `ViewOnregenreport` (missing or unreadable `diskId`), `BillingONStatusERUpdateStatus` (`id`), `ViewOngenreport` (unknown provider), `ViewBillingONHistorySpec` and
`ViewBillingONReview` (unreadable patient, `src/main/java/io/github/carlos_emr/carlos/billing/CA/BillingPatientContext.java:38-39`), `BillingDigUpdate` (missing code or description), `BatchBill?method=remove`
with a malformed row (`web/BatchBillController.java:322`).

**Refusals without a word or with the wrong one**
- `ON/batcherror.jsp:35,45` is titled "Batch Saved" and closes itself after five seconds with the error on it (recorded).
- `web/CreatePaymentTypeController`, `UpdatePaymentTypeController`: an empty name gets a blank 200 (recorded, D26). Right: a message.
- `BillingDeleteWithBillNo` refuses without the attribute `cannotDelete`, so `ON/billingCannotDelete.jsp:53` says "Unable to delete" instead of "cannot delete billed items".
- `web/ManageBillingLocationSaveController`: a code without a description is dropped silently.
- `DbManageBillingformAdd`: after a mistake the typed values are lost, and a very long text makes the address of the redirect too long: 500 (recorded). Right: `PageMessages`, kept input, no text in the address.
- `ON/manageBillingLocation.jsp:153`: "Unable to load billing locations." for an empty list.
- INR: the edit page asks `_billing w`, its save `_admin.billing w`: a user can open and fill in what he cannot save. Found, not changed.
- `ViewSearchRefDocAjax` keeps the names of the specialties in the servlet context until the next restart: a new or renamed specialty does not appear. Found, not changed.

**Language:** refusal texts follow the browser instead of the language of the page (`request.getLocale()`): `web/BillingOnPaymentsController.java:550`, `web/BatchBillController.java:179,332`,
`web/ViewGenRaDescController.java:91`, `on/service/BillingCorrectionService.java:432,1056`, `on/service/InrBatchBillingService.java:154`, `ON/billingONfavourite.jsp:41` → the `Locale` argument.
Texts fixed in English (found, not changed): report upload, GstControl, `billingLreport`, end-of-year dates, payment types, the archive message of the MOH files page, batch `add`.

**Writes**
- The hospital bill (`BillingShortcutPg2Save`) has no `FormSubmissionGuard`: a double click can write its claims twice (read, not run). Prove it with a test first; if it is true, give it a scope of its own like `BILLING_ON_SAVE`.
- Batch `add` looks whether the row exists and then writes, without a lock: two at once make two rows. The same goes for `RemovePaymentType`. Found, not changed.

**Dead code to remove on the way:** `ON/batchBilling.jsp:109-120`, `ON/manageBillingLocation.jsp:54-96`, `ON/manageBillingform.jsp:50-64,86-93`, `ON/inr/updateINRbilling.jsp:67-92`, `ON/billingOHIPsimulation.jsp:55-66`
(and `?html=` in `jsp/administration/leftNav.jspf:198`), the second right check in `ON/viewMOHFiles.jsp:39-41`, `dboperation`/`hotclick` leftovers, comments in Chinese in
`web/ScheduleOfBenefitsUploadController.java:182-183`. For the pages of British Columbia: `jsp/billing/CA/BC/billingCreated.jsp:170` and `jsp/billing/CA/BC/billingView.jsp:149` open `billingResearchCodeSearch.jsp` relative
to the page: 404.

## 7. What I did not look at

- Nothing was run: no build, no server, no browser. Defects without "recorded" are from reading; those marked "read, not run" need a proof first.
- Services, assemblers and validators only where they choose an operation or answer a request; the calculation of claims, the claim file, the remittance import and the reports themselves not at all.
- Pages of British Columbia only where they share code or an address. Whether clinics use the aliases of section 5 from bookmarks is unknown.
- The rights of all 114 addresses were compared with the recorded refusals. The methods of the `-` rows were compared with the recorded answers.
- **Answers that no recording covers**, so the code phase needs tests of its own: every kind of the report upload (the recorded server had no `ONEDT_INBOX`), batch `saved`, the print, add-another and workload
  answers of the bill save, `closeReload`, `adminReload` and `correctionSaved` of the correction, `forceUpdate` and success of the fee schedule upload, the three `cannotDelete` pages, bill type save,
  status update success, flu billing success, `Add3rdPartyPayment` (always 409).
