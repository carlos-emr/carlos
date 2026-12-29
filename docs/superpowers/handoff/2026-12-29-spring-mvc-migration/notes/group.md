# Joining one-page controllers by feature: Ontario billing (branch `group`)

The table of all controllers that are still to be joined is `controller-table.tsv` in the drafts of this branch, with one
sentence for each new controller in `controller-sentences.txt`; the sentence becomes the Javadoc of the class. The models
in the repository are `admin/web/LoginRecordController` with `LoginRecordForm`, and now the classes of the table below.

## State

Two patches on the final base; the second one needs the first. Apply them with `git apply`. If only the generated tables do
not fit because another patch changed them: `--exclude='src/test/resources/mvc/page-*.tsv'`, then next step 1.

- **`group-1-simulation.patch`, finished.** Its tests ran only together with the second patch. The address `/billing/CA/ON/ViewGenSimulation` goes with its controller, its page
  and the code that only it used.
- **`group-2-ontario-billing.patch`, complete, but not proven to the end.** The other 57 one-page classes of Ontario billing
  are 14 controllers. Main code and tests compile.
- Address table: written again and compared with the one before. Every address keeps its methods, right, flags and pages. The
  only differences are the address that goes and three redirects of the service code forms, which the table can show now because
  the handlers return them.
- **Tests, on both patches together:** one run each, on the merged state.
  - The 20 new test classes: 231 passed, 10 failed.
  - 39 classes that were touched or stand beside them: 770 passed, 15 failed. The three test classes that ask about the
    simulation patch are among those that passed.
  - Causes, all repaired and compiled, but **the repairs have not run again**:
    a real defect (`InrClaimPersister` handed on a list that cannot change, so every INR claim for the Ministry would have
    ended in an error; proof is `InrBatchBillingIntegrationTest`); `InrBillPersisterUnitTest` and
    `OhipClaimFileControllerUnitTest` (slips in their set-up); `MutatorActionGetRejectionContractUnitTest` (an address may
    have a handler for GET and one for POST); `FormSubmissionGuardWiringRegressionTest` (asks for the refusal page among all
    pages of an address); `GstControlJspIntegrationTest` (names the page that it draws);
    `SecurityUpdateJspIntegrationTest` (the render server, repaired outside these patches).
  - The list tests in `app/mvc` have never run on these patches.

| New controller | Old class (without `Controller`) and its handler now |
|---|---|
| `BillingEntryController` | ViewBillingOn `show`, BillingEditWithApptNo `showForAppointment`, ViewBillingShortcutPg1View `showHospitalBill`, ViewBillingOnReview `review` |
| `BillingHistoryController` | ViewBillingOnHistorySpecialist `showForSpecialist`, BillingOB2View `showRetiredBill`, ViewBillingOnDisplay `showBill`, ViewBillingOnHistory `show` |
| `InvoiceStatusController` | ViewBillingOnStatus `show`, BillingOnStatusErUpdateStatus `updateRejectedClaim` |
| `ThirdPartyInvoiceController` | ViewBillingOnThirdPartyInvoice `show`, AddThirdPartyPayment `addPayment` |
| `BillingOnCodeSearchController` | ViewBillingCodeSearch `showServiceCodes`, ViewBillingDiagSearch `showDiagnoses`, ViewBillingOnDiagDesc `describeDiagnosis`, ViewBillingCodeSearchAjax `searchServiceCodes`, ViewBillingDiagSearchAjax `searchDiagnoses`, ViewBillingResearchCodeSearch `showResearchCodes` |
| `OhipClaimFileController` | ViewBillingOnMri `show`, ViewOnReportRegeneration `createAgain`, ViewOnReportGeneration `create`, ViewGenSimulation gone, ViewGenGroupReport `createForGroup`, ViewGenReport `createReport` |
| `RemittanceAdviceController` | ViewOnGenRa `show`, ViewOnGenRaError `showErrors`, ViewOnGenRaSettle `settle`, ViewOnGenRaSettle35 `settleWithErrorCode35`, ViewGenRaSummary `showSummary`, ViewGenRaSummaryDetail `showSummaryInDetail`, ViewGenRaDesc `showMessages`, ViewOnGenRaSummary `showSummaryOfProvider` |
| `BillingClipboardController` | ViewBillingClipboard `show`, ViewPrintBillingClipboard `print` |
| `MinistryFileUploadController` | BillingOnUpload `show`, ViewBillingOBECEA `showEligibilityForm` |
| `InrBillingController` | InrBillingUpdate `showEditForm`, ViewInrReport `showReport`, InrBillingCreate `create`, ViewInrBillingGeneration `generate`, ViewOnInrBillingGeneration `generateForOhip` |
| `PaymentTypeController` | PaymentType `show`, EditBillingPaymentType `showEditForm`, CreatePaymentType `create`, UpdatePaymentType `update`, RemovePaymentType `remove` |
| `ServiceCodeFormController` | ManageBillingFormBillType `showBillType`, ManageBillingFormBillTypeSave `saveBillType`, ManageBillingFormDiag `saveDiagnoses`, ManageBillingFormPremium `savePremium`, ManageBillingFormPremiumDelete `deletePremium`, ManageBillingFormDelete `delete` |
| `EndYearStatementController` | PatientEndYearStatement `show`, DemoSearchEndYearStatement `findPatient`, SearchEndYearStatement `search`, PrintEndYearStatementPdf `print` |
| `GstController` | GstReport `showReport`, GstControl `showRate` and `changeRate` |

  All in `billings/ca/on/web`. New beside them: `BillingOnCodeSearchForm`, `BillingOnDiagnosisSearchForm`,
  `EndYearStatementForm`, `InrBillForm`; in `service` `InrBillPersister`, `InrClaimPersister`, `PaymentTypeService`; in
  `support` `BillingPatientNumber`. `InrBatchBillingService` has the rules of an INR batch now, the controller only the token
  of the form and the answer.
- Names that differ from the table: `showEligibilityForm` (it shows the form, not a response), and `/admin/GstControl` has
  a handler for GET (`showRate`) and one for POST (`changeRate`).
- 32 old test classes became 20 and a fixture. What the old ones asked is asked in the new ones, except: "wrong HTTP method" and "no
  session" tests (the servlet answers both), tests that read source text, and tests that only repeated a declaration.

## Not finished

- **Not run:** the other tests of Ontario billing (assemblers, services, validators), a browser, a packaged server.
- **Coverage floors:** the floors of the 57 deleted classes are deleted. New ones have to be measured for every new class
  named above, for the changed `InrBatchBillingService`, `PaymentTypeController`, `OhipReportGenerationService`,
  `OhipClaimExtractService`, and for `LoginRecordController` and `LoginRecordForm`.
- **Full Checkstyle and the encoder check** have not been run on these patches. These checks passed: no Struts, write
  ownership, names of tests, refusal texts, coverage tests, licence headers, and the import rules on the changed files.
- **Differences in an answer** that belong in the description of the pull request:
  - `/billing/CA/ON/ViewGenSimulation` is gone. It made a preview of the claims that no page showed;
    `/billing/CA/ON/ViewBillingOHIPsimulation` makes and shows its own.
  - A refused INR batch and the messages of a remittance advice speak the language of the page
    (`InrBatchBillingServiceUnitTest.shouldSayWhy_inTheLanguageOfThePage`).
  - A write that fails in the settings of the service code forms gives the usual 500 page with an incident number instead of
    a sentence of its own. A write that fails while the script that closes the INR window is sent is an error, too.

## Next steps

1. Apply the two patches and write the generated tables again, now and after every merge, because lines of both sides can
   stand in them: `mvn test -Dtest='PageRouteTableUnitTest,PageDataUnitTest' -Dcarlos.updateRouteSnapshot=true`. The run that
   writes fails once, the next one passes. Compare with `compare-address-table.py <old> <new>` (drafts of this branch).
2. Run first the seven classes named above under "Causes" and the list tests in `app/mvc` and `sec/PublicPagesUnitTest`, then
   all tests of Ontario billing (`mvn test -Dgroups=billing`). Then open in a browser: a bill from the schedule up to its
   save, the bill of an appointment, the history, the invoice list, the two code searches, INR billing with one and with two
   rows, the claim files, the remittance advice, the settings of forms and payment types, the end of year statement as PDF.
   INR deserves the closest look: its rules moved from the page into `InrBatchBillingService` and two persisters.
3. The patch of the Ontario billing module changes files that are deleted here: `ViewBillingOnStatusController` and tests of
   one-page classes. Leave those parts out. Its change of the status page (no cache headers of its own) is already in
   `InvoiceStatusController.show`, with the test `shouldKeepTheCacheHeaders_thatEveryPageGets`.
   `UpdateBillingOnCorrectionController` belongs to that module; here only the name of its result changed to the name of the
   page, because `CommittedBillingView` returns page names.
4. The other controllers of this part, one commit for each area, in any order. Nothing of them is written yet:

| New controller | Old class, handler, address |
|---|---|
| `prescript.web.DrugProfileController` | prescript.gate.ViewListDrugsController#rxViewListDrugs → `list` /rx/ViewListDrugs; prescript.gate.ViewListDrugsController#viewListDrugs → `listInCarlosRx` /carlosrx/ViewListDrugs; prescript.gate.ViewChartDrugProfileController#rxViewChartDrugProfile → `showProfile` /rx/ViewChartDrugProfile; prescript.gate.ViewChartDrugProfileController#viewChartDrugProfile → `showProfileInCarlosRx` /carlosrx/ViewChartDrugProfile; prescript.gate.ViewDisplayMedHistoryController#rxViewDisplayMedHistory → `showHistory` /rx/ViewDisplayMedHistory; prescript.gate.ViewDisplayMedHistoryController#viewDisplayMedHistory → `showHistoryInCarlosRx` /carlosrx/ViewDisplayMedHistory; prescript.gate.ViewPrintDrugProfile2Controller#rxViewPrintDrugProfile2 → `print` /rx/ViewPrintDrugProfile2; prescript.gate.ViewPrintDrugProfile2Controller#viewPrintDrugProfile2 → `printInCarlosRx` /carlosrx/ViewPrintDrugProfile2; prescript.gate.ViewShowPreviousPrintsController#rxViewShowPreviousPrints → `showEarlierPrints` /rx/ViewShowPreviousPrints; prescript.gate.ViewShowPreviousPrintsController#viewShowPreviousPrints → `showEarlierPrintsInCarlosRx` /carlosrx/ViewShowPreviousPrints; prescript.gate.ViewStaticScriptController#rxViewStaticScript2 → `showPrescriptionsOfDrug` /rx/ViewStaticScript2; prescript.gate.ViewStaticScriptController#viewStaticScript2 → `showPrescriptionsOfDrugInCarlosRx` /carlosrx/ViewStaticScript2 |
| `prescript.web.DrugInformationController` | prescript.gate.ViewDrugPriceController#rxViewDrugPrice → `showPrice` /rx/ViewDrugPrice; prescript.gate.ViewDrugPriceController#viewDrugPrice → `showPriceInCarlosRx` /carlosrx/ViewDrugPrice; prescript.gate.ViewLimitedUseCodeController#rxViewLimitedUseCode → `showLimitedUseCodes` /rx/ViewLimitedUseCode; prescript.gate.ViewLimitedUseCodeController#viewLimitedUseCode → `showLimitedUseCodesInCarlosRx` /carlosrx/ViewLimitedUseCode; prescript.gate.ViewRenalDosingController#rxViewRenalDosing → `showRenalDosing` /rx/ViewRenalDosing; prescript.gate.ViewRenalDosingController#viewRenalDosing → `showRenalDosingInCarlosRx` /carlosrx/ViewRenalDosing; prescript.gate.ViewInteractionDisplayController#rxViewInteractionDisplay → `showInteractions` /rx/ViewInteractionDisplay; prescript.gate.ViewInteractionDisplayController#viewInteractionDisplay → `showInteractionsInCarlosRx` /carlosrx/ViewInteractionDisplay |
| `prescript.web.PrescriberSettingController` | prescript.gate.ViewSetDefaultAddrController#rxViewSetDefaultAddr → `saveAddress` /rx/ViewSetDefaultAddr; prescript.gate.ViewSetDefaultAddrController#viewSetDefaultAddr → `saveAddressInCarlosRx` /carlosrx/ViewSetDefaultAddr; prescript.gate.ViewUpdateHiddenResourcesController#rxViewUpdateHiddenResources → `hideResource` /rx/ViewUpdateHiddenResources; prescript.gate.ViewUpdateHiddenResourcesController#viewUpdateHiddenResources → `hideResourceInCarlosRx` /carlosrx/ViewUpdateHiddenResources; prescript.gate.ViewTopLinksController#rxViewTopLinks → `showTopLinks` /rx/ViewTopLinks; prescript.gate.ViewTopLinksController#viewTopLinks → `showTopLinksInCarlosRx` /carlosrx/ViewTopLinks |
| `messenger.pageUtil.MessageComposeController` | messenger.pageUtil.MsgViewCreateMessageController → `show` /messenger/ViewCreateMessage; messenger.pageUtil.MsgSendDemographicMessageController → `showForPatient` /messenger/SendDemoMessage; messenger.pageUtil.MsgClearMessageController → `clear` /messenger/ClearMessage; demographic.pageUtil.DemographicLinkMsgController → `findPatient` /demographic/DemographicLinkMsg; messenger.pageUtil.MsgCreateMessageController → `send` /messenger/CreateMessage |
| `messenger.pageUtil.MessageAttachmentController` | messenger.pageUtil.MsgViewAttachmentController → `show` /messenger/ViewAttach; messenger.gate.ViewAttachmentFramesetController → `showFrames` /messenger/attachmentFrameset; messenger.pageUtil.MsgViewPDFAttachmentController → `showPdfs` /messenger/ViewPDFAttach; messenger.pageUtil.MsgPreviewPDFController → `choosePdfs` /messenger/PreviewPDF; messenger.pageUtil.MsgAdjustAttachmentsController → `adjust` /messenger/AdjustAttachments; messenger.pageUtil.MsgViewPDFController → `downloadPdf` /messenger/ViewPDFFile |
| `messenger.pageUtil.DocumentTransferController` | messenger.pageUtil.MsgTransferSelectItemsController → `chooseItems` /messenger/Transfer/SelectItems; messenger.pageUtil.MsgTransferPostItemsController → `sendItems` /messenger/Transfer/PostItems |
| `eform.web.EFormGroupController` | eform.actions.AddGroupController → `add` /eform/addGroup; eform.actions.DeleteGroupController → `delete` /eforms/delGroup; eform.actions.AddToGroupController → `addForm` /eform/addToGroup; eform.actions.RemoveFromGroupController → `removeForm` /eforms/removeFromGroup |
| `eform.web.EFormLibraryController` | eform.actions.DelEFormController → `delete` /eform/delEForm; eform.actions.RestoreEFormController → `restore` /eform/restoreEForm |
| `eform.web.PatientEFormController` | eform.actions.RemEFormController → `remove` /eform/removeEForm; eform.actions.UnRemEFormController → `restore` /eform/unRemoveEForm |
| `eform.web.EFormDisplayController` | eform.gate.ViewEFormAddDataController#efmformaddData → `showNew` /eform/efmformadd_data; eform.gate.ViewEFormShowDataController#efmshowformData → `showSaved` /eform/efmshowform_data |
| `prevention.web.PreventionController` | prevention.gate.ViewPreventionIndexController#viewPreventionIndex → `show` /prevention/ViewPreventionIndex; prevention.gate.ViewAddPreventionDataController#viewAddPreventionData → `showForm` /prevention/ViewAddPreventionData; prevention.gate.ViewAddPreventionDataDisambiguateController#viewAddPreventionDataDisambiguate → `chooseVaccine` /prevention/ViewAddPreventionDataDisambiguate |
| `tickler.pageUtil.TicklerController` | tickler.gate.ViewTicklerMainController → `showList` /tickler/ViewTicklerMain; tickler.gate.ViewTicklerDemoMainController → `showListOfPatient` /tickler/ViewTicklerDemoMain; tickler.gate.ViewAddTicklerController → `showAddForm` /tickler/ViewAddTickler; tickler.gate.ViewTicklerEditController → `showEditForm` /tickler/ViewTicklerEdit; tickler.gate.ViewTicklerSuggestedTextController → `showSuggestedTexts` /tickler/ViewTicklerSuggestedText; tickler.gate.ViewIndexController → `showIndex` /tickler/ViewIndex |
| `form.pageUtil.FrmXmlUploadController` | form.gate.ViewFormXmlUploadController → `show` /form/formXmlUpload; form.pageUtil.FrmXmlUploadController → `upload` /form/xmlUpload |
| `eform.web.EFormReportToolController` | admin.gate.ViewEformReportToolController → `show` /admin/ViewEformReportTool |
| `eform.web.EFormErrorController` | eform.EformLogErrorController → `show` /eform/logEformError |

   The rules, decided already:
   - One class is one feature, at most about 600 lines or 15 handlers, handlers in the order a user meets the pages. A right
     stands on the class only if all its handlers need exactly the same, otherwise on each handler.
   - Up to three values are `@RequestParam`; from about five on they are a `record XxxForm` with the names of the page. Look
     first whether a page or script sends a name twice: a `String` component joins the values with ", ", `@RequestParam` and
     `getParameter` take the first.
   - No controller uses another one. No catch that only logs: the exception goes on to the error page.
   - A test class per controller: rights of all pages in one parametrised test (`DeclaredRights.assertNeeds`), then the
     behaviour with plain arguments. `PageServletFixture` only where address, right or form are the question. No tests for a
     wrong HTTP method; `PageRequests.answer` and `executeAction` are not used in new tests.
   - A file that holds moved code keeps the notices of its sources. The long McMaster notice stands in the sources of
     `MessageCompose`, `MessageAttachment`, `EFormGroup`, `EFormLibrary`, `PatientEForm` and `FrmXmlUpload`.
   Traps:
   - Messenger: `MsgCreateMessageController#send` has 177 lines. Who gets a message and what is attached are rules and go
     into a service. The blocks in `MsgSendDemographicMessageController` and `MsgTransferPostItemsController` that make the
     session bean of the messenger stay as they are until there is one resolver for it. `MessengerGroupController`,
     `MessageListController` and `MessageController` belong to the table of the prescription module, as do
     `MsgAttachPDFController`, saving a tickler and the two prevention settings pages; they join these classes later.
   - Prescriptions: `/rx/...` and `/carlosrx/...` lead to different JSP files, so both handlers stay. The check for the
     patient is one private method over `RxRequestedPatientAccess.require(..., "_rx", "r")`.
   - `EFormDisplayController`: the class says `@RequiresSignIn`, because the right depends on the request (patient, form, role of
     the form); the checks inside the handlers move with them unchanged.
   - `/form/xmlUpload` takes a file; its handler keeps the mark for uploads.
5. Four classes only get a better name and place (lines "alone" of the table): `DocumentQueueController`,
   `UsageReportController`, `WorkFlowListController`, `SignatureControlController`.
6. `integration-groups.md` (drafts): 58 small classes of the integration module become 18 controllers. Lines with "*" are
   written with the module, the others as in step 4.

## Found, not changed

- `CLAUDE.md:1412` and `docs/test/modern-test-framework-guide.md:159` name `PageControllerExampleTest`, which does not exist.
- `HttpMethodGuardFilter.java:357` lists `ongenreport.jsp`, a page that is gone; the list goes with the filter.
- `docs/superpowers/plans/2026-12-10-ontario-billing-inherited-defect-fixes.md` names old classes; it is a record of its day.
