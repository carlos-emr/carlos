# Module `rx`: prescriptions, favourites, allergies, pharmacies, DrugRef, messages, ticklers, preventions

The plan as it is valid now. It goes with the table `rx-operations.tsv` (one row per operation: old address and parameter, new address, HTTP methods, right, firewall, callers, remark; `dead` = goes).
The addresses `/messenger*`, `/tickler/*`, `/prevention/*`, `/cvc`, `/admin/phoneReview` have notes of their own (`rx-2.md`), which say what is finished and correct this plan where they differ.
104 classes, 194 addresses (72 below `/rx`, 72 below `/carlosrx`, 23 messenger, 14 tickler, 8 prevention, 5 others). 29 controllers and two JSPs chose code by a request value. 54 of the 97 old
addresses with a table row go: 31 gave their operations to new addresses, 23 are second names, copies or were never used. Line numbers are those of 29 December 2026 before the first portion; they move a little.

**Done**: pharmacies, DrugRef, the pharmacy service. **Next**: allergies (draft written). Then the removal of the retired way of saving, then class by class. Details of the state: the notes of the branch.

## 1. Open, and decided

**Open, a question for the owner: R1** (each change of a tickler overwrites `tickler.creation_date`, a fault that came with the release line): touches `/tickler/EditTickler` and the four addresses that complete and delete.

**Decided on 29 December, and what follows**
- **Names.** All new names begin with a small letter: `/rx/writeScriptNewDrug`, `/rx/writeScriptSaveAllDrugs`, `/rx/writeScriptParseInstructions`; the same below `/carlosrx`. Of a pair `name`/`name2` the plain name stays:
  `addAllergy`, `addReaction`, `searchAllergy`, `deleteFavorite`; `addFavorite` instead of `addFavorite2`, `addFavoriteStaticScript`, `addFavoriteWriteScript`. `/rx/…` and `/carlosrx/…` stay separate addresses and pages.
- **What stays without a button**: the five addresses of #5340 (`ViewSideLinksEditFavorites2`, `ViewSideLinksNoEditFavorites`, `ViewSideLinksNoEditFavorites2`, `ViewTopLinks`, `ViewInteractionDisplay`) and their copies below
  `/carlosrx`, because `docs/rx/release-2026.08-recovery.md` says that installed forms or outside tools may use them. All eight pages of the favourite editor and its side lists stay.
- **Rights stay exactly as they are**, a repair of about 20 lines is made with a test that failed before and a line in the list of changes, anything bigger is listed. Audit texts with old class names stay.
- **Order of the commits**: moved code first, unchanged, in a commit of its own; then the split; then the repair.
- **The retired full-page editor stays**, only below `/rx`: `jsp/rx/WriteScript.jsp`, `rx-legacy-sig.js`, `LegacySigPreviewService`, `RxWriteScriptForm`, their tests. It gets
  `/rx/writeScriptPreviewQuantity` and `/rx/editStashCard`, and uses `/rx/deleteStashCard` and `/rx/addFavorite` of the cards of today.
- **Only `/rx/writeScript` stays**: GET shows the prescribing page (old bookmarks); POST with `action` tells the user of an old form whether the prescription was saved (`reconcileRetiredSave:2512`,
  #7584, `docs/rx/prescribing-quantities.md:63`). Firewall rule 1107 stays for it.
- **The documents about the parser stay right unchanged** if the class that works on the cards and answers the old form keeps the name `RxWriteScriptController` (`docs/sig-parser.md:498`,
  `docs/rx/prescribing-quantity-calculation.md:11,70`); only :10 and :29 of the second name requests that get an address.
- `/prevention/AddPrevention` refuses `delete` with 400: an old open page would save where it wants to delete. "Save & Submit" gets its own address, hidden as today.
- Old addresses refuse only values that chose another operation. Still accepted: `method=fetch` of `/messenger`, `method=view` of `/admin/phoneReview`, the `method` of the two tickler edits,
  `action=Save`, `action=close`, `method` of `reorderDrug`, `hideCpp`, `GetRxPageSizeInfo`.

## 2. The operation classes

- **Cards.** `RxWriteScriptController` (3,552 lines, 8 addresses): exact `parameterValue` in a switch (:237-262), for two of its values also `action` (`isCardAction:166`). A foreign or repeated
  `action` is answered 409 (:225-235), an unknown value with a blank 200 (:264).
  - **First commit: remove the old way of saving, which no request reaches**, more than 90 methods and 37 form fields, about 800 lines: `execute:271-305,320-333`, `updateSelectedCardLocked:336`,
    `firstDrugForm:605`, `reportLegacyFavoriteEndDate:614`, `applyLegacyCourse:620`, `submittedLegacyCourse:638`, `legacyNeedsProductReview:883`, `unchangedStaleDose:897`, `validLegacyDose:2649`,
    `saveDrug:2844` (only tests call it), `checkNoStashItem:2994`, the fields (:3105-3552). `legacyForm:2507` is always false and goes; the flag of that name in `RxStashSaveService` and
    `RxSaveRefusals` stays, `reconcileRetiredSave:2531` passes `true`.
  - Still used: by the cards `isUnchangedRenewalSubmission:581`, `validCustomName:609`, `parseLegacyDate:660`; by the retired editor `previewLegacyQuantity:1633`, `parseOptionalSiteOverride:1695`,
    `parseOptionalBoolean:1707`. Its page has the fields in `RxWriteScriptForm` (`WriteScript.jsp:1284-1290`).
  - **Then, in a commit of its own, four controllers**: `RxWriteScriptController` keeps `/rx/writeScript`, the answer to the old form, the changes of a card (500 lines: `updateDrug`, `updateProperty`,
    `updateSpecialInstruction`, `saveCustomName`, `normalDrugSetCustom`) and the preview of the retired editor (100). New: cards onto the page (500: `createNewRx`, `newCustomDrug`, `newCustomNote`,
    `iterateStash`, the list of renewals :755-808); saving (550: `updateSaveAllDrugs:1997`, receipts); look-ups and the saved drug (260).
  - They share only `stagedCard:3037`, `formText:601`, `specialInstructionValue:1766`, `calculateStagedQuantity:1594`, `submittedReceiptToken:2542` and the refusals (:2625-2646, :2692-2728 →
    `RxSaveRefusals`). `setRenderedCards:1221` and `stageNewCard:1242` move into the class that keeps the cards (used by `RxUseFavoriteController:207,208`, `RxRePrescribeController:738,836,944`).
- `RxRePrescribeController` (1,081): exact `method` (:134-150): `reprintPrescription`, and four operations that put saved drugs onto the page and share `stageReRxCopy:960`, `recordReRxSource:988`,
  `isOwnedByBeanPatient:1047`, `requestedDrugId:579`, two refusals (:1012, :1025). `/rePrescribe` goes together with a form without a button (`SearchDrug3.jsp:1213`, `SearchDrug.jsp:974`): only
  `reprint()` and `RePrescribe()` of `rx.js` would submit it, and nobody calls them.
- `RxStashController` (335): `deleteStashCard` for all pages, `editStashCard` for the retired editor alone; `setStashIndex:117,146,178` and the field `action` go. Tests that set the field:
  `RxStashControllerUnitTest:179,197,471,494,510,528`, `RxStashWriteIsolationUnitTest:179,197,221,1050,1098,1115,1131`, `RxPatientWriteAuthorizationUnitTest:152-161,501-503,537-541`.
- `RxDeleteRxController` (631): exact `parameterValue` (:160-224), three handlers; the note for the chart stays one private method. `RxSearchDrugController` (428): results page and two JSON answers;
  the field `demographicNo` is written while searching (:154) → local value; the JSON refusal `search_forbidden` (:106) stays. `RxReasonController` (304): add, archive; GET shows the window.
  `ViewUpdateFormController` (140): page and one update. `RxClearPendingController`: one operation left.
- `RxViewScriptController` (352): `saveAndPrint=true` stamps the signature → `viewScriptWithStamp`, POST. Showing a prescription by its number, and the open reprint, stay one handler. A POST without a
  number saves the open cards (`viewStashLocked:215`, there :239-300): no sender since c62810dca6 (#3908), the pages always have a number. It goes → 400.
- **Favourites.** `RxFavoriteGroupsController` (149): one `execute` with a switch on `command` inside one transaction and one claim of the form, shared answers 400, 404, 409 → the page (GET) and six
  POST handlers that hand their change to one private method. `CopyFavoritesController` (257): `dispatch`; its private methods hand values to each other as request attributes (:97, :139, :166, :248) →
  arguments and model. `RxAddFavoriteController` (416), `RxUseFavoriteController` (247): one operation each. `RxUpdateFavoriteController` (478): only `ajaxEditFavorite:145` is used → `saveFavorite`
  with a form; the whole-page way with its 14 fields (:337-364) has a form without a button (`EditFavorites2.jsp` rx :236, carlosrx :238) and goes.
- **Allergies.** `RxShowAllergyController` (423): list and `allergyData` → `checkDrugAllergies`; `reorder` has no sender and goes. `RxDeleteAllergyController`: inactivate, reactivate.
  One controller, `RxAllergyController`: section "Next portion".
- **Messenger.** `MsgMessengerAdminController` (589): `remove` is three operations, told apart by missing fields (:303-336) → three addresses; `delete` and `update` have no sender and go. The changes
  answer JSON or an empty page, and `MessengerAdmin.jsp` builds every address with the context path: no relative link breaks. `MsgMessengerCreateGroupController` (230): creating is a copy of
  `/messenger?method=create`; renaming becomes `/messenger/RenameGroup`.
- `MsgHandleMessagesController` (481): buttons `reply`, `replyAll`, `forward`, `delete`; shared: access to message and chart (:186-204). `MsgDisplayMessagesController` (290): three buttons, the same
  call with another change. `MsgDisplayDemographicMessagesController`, `MsgViewMessageController`: page and one POST operation (unlink, link); opening a message marks it as read, on GET too
  (a read that writes): stays. `MsgAttachPDFController` (658): attach and `isPreview` → `PreviewChartItem`.
- **Ticklers.** `DbTicklerMainController` (186), `DbTicklerDemoMainController` (176): the first letter of `submit_form` decides, anything else reactivates. The same loop twice → one service method,
  four handlers. `EditTicklerController` (496) and its subclass `EditTicklerTextSuggestController`: two independent controllers, the hook `suggestedTextRoute()` goes.
- **Preventions.** `AddPreventionController` (629): save, save and submit, delete share the check of the chart, the claim of the form (:297-318), pregnancy lock, transaction, audit (:440-444). The two
  settings pages save inside the JSP (`PreventionManager.jsp:111-147`, `PreventionListManager.jsp:99-101`): this code moves into three POST handlers that answer with the page again.
  `VaccineCatalogueController` (110): two JSON answers, `/cvc` goes. `phone/review/PhoneReviewController` (116): page and `phoneReviewMarkSeen`.

**Tests of the old way of saving**: 39 calls of `setAction` on `RxWriteScriptController`, four tests that call `saveDrug`. WI = `RxWriteScriptControllerWriteIsolationUnitTest`, CC =
`RxWriteScriptControllerCardCorrectionUnitTest`, RC = `RxSaveReceiptCommitIntegrationTest`, PA = `RxPatientWriteAuthorizationUnitTest`; numbers are the lines of the methods.

| old test | what it proves | proof for the cards of today |
|---|---|---|
| WI:514 | another window closes a card during the save | WI:287 |
| WI:724,739,790,852 | no patient, no workspace, no card: 409; not POST: 405 | WI:833,876,967,989; CC:1147 |
| WI:1065; CC:2263,2304,2454 | wrong dose refused before anything changes; unknown maximum and exact fraction kept | CC:1339,1353,1366,2751,2827,2854,3103 |
| WI:1331,1432; CC:2018 | saved twice, a card the form does not know, refills changed elsewhere: 409 | WI:324,1093; CC:3197 |
| WI:1480,1510,1534 | impossible dates refused, real and partial ones taken | CC:3418,3435 |
| WI:1554,1627; CC:3504 | course, end date, amount and unit of the stored row | WI:1583; CC:3273,3487,3935,3974,5139 |
| WI:1674,1715 | course of a favourite without a usable end date | CC:229,243 |
| WI:1031; CC:2689; CC:2734; CC:5043 | first of several forms; missing values stay missing; name of an imported drug; old hints and wrong course | `RxChooseDrugControllerUnitTest:153`; CC:2387; WI:457; `StagedSigStateMachineUnitTest:868` and CC:5139 |
| CC:1549,2227 | new product with old directions or amount must be looked at again | CC:1668,1708,4283 |
| CC:2041,2088 | doubtful directions refused, unchanged renewal exempt | `assertDirectionsSaveRefused` CC:1006 (called at :748,762,806,861,976); CC:2134,4185,4233. **New test**: doubtful directions on the SECOND card refuse the whole save (400), nothing is written, the first card is unchanged |
| WI:753,820,914; PA:531 | the page without a workspace, without the right | stay without `setAction`, as tests of the page `/rx/writeScript` |
| RC:176,510,531 (`setAction` at :323,420) | answer to an old form after a lost reply | stay, but send `action=updateAndPrint` as a parameter: today they set the field and run :287-304, which no request reaches. The real answer is proved in WI:621,644,676,689,700 |
| `saveDrug`: WI:172,552; RC:546; `RxWriteScriptControllerIntegrationTest:1071` | nothing saved without patient or cards; saved twice | WI:287,925,967; RC:452,469; integration test :1054 |
| WI:765; CC:5381; PA:629 | all fields of a card at once; refusal of the old save as a page | go: nothing does this any more (`updateSaveAllDrugs` is in the same list, PA:157) |

## 3. Addresses and parameters made from parts

| where | what is built | what I do |
|---|---|---|
| `share/javascript/rx-sig-card.js:203,212` | directory from `data-rx-action-path`, `/UpdateScript` or `/WriteScript`, `action` in the body | two whole addresses; new hash in `rx/SearchDrug3.jsp:249`, `carlosrx/SearchDrug.jsp:242` |
| `jspf/rx-card-*.jspf`: properties :11,79; save :25,64; custom-name :22,26; search :30,34; calculation :22,54,91; resources :12 | directory from `rxActionPath` (both pages :127) | the operation becomes the last part; `rxActionPath` stays, the fragments serve both directories |
| `jspf/rx-card-recovery.jspf:63` | "not saved" or "unclear": does the address of the answer end with `/WriteScript`? | must name `/writeScriptSaveAllDrugs`; otherwise an unclear answer is shown as "not saved" and the prescription may be written twice |
| retired editor: `rx-legacy-sig.js:376,497-498`; `rx/WriteScript.jsp:1253,1260,1982-1989,2021` | the preview goes to the `action` of the form with `parameterValue`; `submitPending` sets `action` | a second attribute of the form has the address of the preview, new hash at :91; `submitPending` chooses one of two whole addresses |
| `rx-allergy-dialog.js`: share :114-116,411; carlosrx/js :113-115,406,479 | table of address ends that chooses the error text | names without the digit; `deleteAllergy2` becomes two, the texts stay |
| `ShowAllergies2.jsp` rx :324-328,399; carlosrx :316-320,370 | expression `addReaction` → `addReaction2`; `indexOf("deleteAllergy")` reloads the list | the expression goes; compare with the two new addresses, otherwise the list is not reloaded |
| `CopyFavorites2.jsp` rx :85,88,95; carlosrx :93,96,103; `FavoriteGroups.jsp` rx :38-41, carlosrx :53-56 | hidden `dispatch`; buttons named `command` | `formaction` on the buttons |
| `ticklerMain.jsp:1042,1075-1085`, `ticklerDemoMain.jsp:848,1134-1144` | hidden `submit_form` set in `onclick` | `formaction`; the question before deleting stays |
| `DisplayMessages.jsp:356-364`, `DisplayDemographicMessages.jsp:179,232`, `ViewMessage.jsp:249`, `generatePreviewPDF.jsp:203-219` | address with search and sort order; relative address; `isPreview` set by script | `formaction` with the same list parameters; whole addresses |

- **The save sends the whole form** (`new FormData(drugForm)`, `rx-card-save.jspf:22,61`) with the radio button `method=searchAllCategories` and `wildcard` of the drug search; so does the search
  (`rx-card-search.jspf:30`). `/writeScriptSaveAllDrugs` and `/searchDrugSuggestions` must not refuse a parameter `method`. `RxStashSaveService:101` leaves both out when it compares; that stays.
- `dxCodeSearchJSON` with `'method=search' + codingSystem` (`rx/prescribe.jsp:740-742`, `carlosrx/prescribe.jsp:651-653`): `demographic` changes it. Decide by directory only, nothing to do:
  `CarlosRxFilter`, `rx-patient-context.js` (their tests use old names as examples), `RxPageResolver:55-65`, `chartspace.js:518-519`.
- `scripts/drugref-update-playwright-checks.js` stops the request that would start a real rebuild of the drug database (15 to 60 minutes, data from Health Canada). It knows the new address `/rx/startDrugrefUpdate`; whoever
  changes that address changes the check in the same commit. The guard for faxes (`rx-fax-request-guard.js`) looks at `/form/createcustomedpdf` and does not change.
- **Checks that count, hold or stop a request by its old address or parameter.** A forgotten one does not fail: it proves nothing, or lets a real save through: `allergy-rx-alert:540`,
  `rx-interaction-warnings:200` (both stop the save), `rx-card-input-validation:109,149,165`, `rx-delete-drug:77`, `rx-entry-guards:18`, `rx-inline-dose:31,67`, `rx-medication-preservation:177`,
  `rx-favourite-card-handoff:36`, `rx-favourite-actions:52`, `rx-search-keyboard:65`, `rx-edit-discontinue:98-107`, `rx-favorites-choose-drug:426,445-449`, `rx-save-failure-retry:123-125`,
  `rx-discarded-card-callback:24-28,62,68`, `rx-stash-deletion:59,107,153,236,320`, `rx-stash-patient-isolation:152,288-291,438,498-505`, `rx-legacy-null-fields:126-129`, `inactive-drug-status:54-57`,
  `gap-encounter-rx-pharmacy-order:80-86,167-171,201,232`, `messenger-group-admin:350,394,419,446,464`, `messenger-reply-send-archive:183`, `messenger-pdf-attachments-server-render:138`,
  `demographic-relations-pdf-labels:213`, `tickler-stale-selection:13`, `lib/tickler-confirmation.js:52`. The others wait for the request and fail loudly; the column `callers` names them. The same for
  tests that demand the ABSENCE of an old form: `RxPatientLinkJspRegressionUnitTest:280`, `rx-stash-card.test.js:336-337`, `carlosrx-print.test.js:634`, `messenger-send-archive.test.js:34`.
  `h.assertRefused` (`lib/playwright-harness.js:1763`) does not accept a 404: a check that an old address is gone compares by itself.
- **Firewall** (`debian/assets/modsecurity/REQUEST-900-EXCLUSION-RULES-BEFORE-CRS.conf`), exact names in both directories (`^/carlos/(?:rx|carlosrx)/…`): 1108 (:1502) `writeScriptNewCustomDrug`,
  `writeScriptChangeToCustomDrug`, `writeScriptSaveCustomName`, `writeScriptUpdateSpecialInstruction`; 1109 (:1532) `writeScriptParseInstructions`; 1110 (:1544) `discontinueDrug`; 1147 (:1610)
  `addFavorite`; 1112 (:1622) `saveFavorite`; 1113 (:1646) `addAllergy`; 1114 (:1658) `addDrugReason`, `archiveDrugReason`; 1115 (:1676) `addPharmacy`, `savePharmacy`; 1111 (:1568) and 1149 (:2417)
  also `/carlosrx/ViewAddRxComment`, `/carlosrx/WriteToEncounter`; 1117 (:1719) also `AddPreventionAndSubmit`, `DeletePrevention`; 1099 (:1282) all of these and `writeScriptSaveAllDrugs`, whose
  numbered fields are free by name (`RESPONSE-999-…:159-170`; its comment :52 names the old address). With them: `ClinicalProseWafExclusionRegressionTest:157-172` (keeps 1099 equal to the other rules,
  :492-546), `waf-exclusion-routes.test.js` (fails when a rule names an address that is gone), `check-clinical-policy.py:75,80,845-863,1123-1178,1345,2430`, `lib/waf-corpus-rows.js`,
  `waf-clinical-text-corpus.test.js:379-667`. Proof with the real engine, for both directories.
- **The class name `RxWriteScriptController`** in the log: `lib/rx-server-log-prerequisite.js:40` looks for this logger with `listPreviousInstructions`; when it finds nothing, checks are SKIPPED. Also
  `rx-discarded-card-callback:119`, `rx-info-log-prerequisite.test.js:11,78`, `waf-clinical-text-corpus.test.js:515`. After the division they name the class that has the operation.
- `docs/cds-spec-review.json` holds the checksum of this class and of `RxStashSaveService`, names both (:3659-3660) and four tests as evidence (:3680-3682, :3686), three of them about the old form;
  `docs/cds-spec-crosswalk.json` is made from it. Every change of the two classes needs the new checksum and a review note, the division the new class names (`scripts/cds-spec-crosswalk.py --check`).
  `docs/cds-export.md:6233,6337` names methods that move to other classes.
- **Lists and tests that name old addresses**: `MutatorActionGetRejectionContractUnitTest:670-681,1059-1191,1281,1604-1712,1779,1858`, `Consolidated3043FieldShimRegressionUnitTest:124-169`,
  `RxPatientLinkJspRegressionUnitTest:76-77`, `lib/mutation-families.js:614`, `lib/authz-read-routes.js` (about 30 places), `carlosrx-module.test.js:29,42-43` (needs `WriteScript` and `rePrescribe2`),
  `HttpMethodGuardFilter:209-218` (goes later), `rx-legacy-editor-form.test.js`, `rx-medication-preservation:223`, `rx-favorites-choose-drug:387`.
- Documents: `docs/rx-per-patient-session-state.md:19,51,55`, `docs/rx/prescribing-quantity-calculation.md:10,29`, notes in `scripts/playwright-suite.json:8276,14394,15529,15544,15574,15589`. Records
  of the past stay (`docs/ui-tests/app-findings-log.md`, `docs/testing/release-2026.08-*.json`, `scripts/coverage/evidence`). `cvc…` in the language files and `carlos.properties:1364` is no address.

## 4. What the programs cannot do

- No upload class, nested name, value bound to an entity or `SpringUtils.getBean` in a controller.
- **Base classes with hooks**: `AbstractPreventionGateController` (five subclasses) → five simple handlers with their declared right; `EditTicklerController` (section 2).
- **Controllers used by others**: two in section 2; `MsgAttachPDFController.canReadItem:460` by `generatePreviewPDF.jsp:146-152`, `PDFS_TOO_LARGE:159` by `MsgCreateMessageController:370`, five nested
  types by `MsgAttachPdfConfiguration:32-36`; `ForwardDemographicTicklerController.PATIENT_DROPPED_FOR_DOCUMENT` by `ticklerAdd.jsp:103,141`.
- **Undeclared answers** (`ReturnedOutcomesUnitTest`): "Logout" in `AddPreventionController:164`, `RxChoosePatientController` (never without a session: go); "success" in `RxAddFavoriteController` and
  `RxAddAllergyController` (caught by `thenShow`); those of `RxRePrescribeController` and `RxWriteScriptController` end with the split; `attachmentsRefused`, `staleRefused` in
  `EditTicklerTextSuggestController`: other half of the class.
- **A request header chooses the answer**: `ViewPreview2Controller:98` answers 204 or 409 ("is the printed prescription still current") when `X-Carlos-Rx-Print-Review` is there. The one sender (`carlosrx/print/actions.js:198`) asks by GET, not by POST, and `PageDeclaration:104` refuses a choice by header. The question changes nothing and makes the same checks
  as the page: it stays in one handler at the same address. A POST would need the token and gain nothing.
- **Relative redirect to `error.html`** when the state of the patient is missing, in ten places of seven classes: the page exists in both directories → `redirect:/rx/error.html`.
- **Refusals in a form of their own** (JSON or a redirect that a page reads; they stay as they are, with `@RequiresSignIn` and the check in the handler): JSON in `TicklerListController:110,115,130`, `VaccineCatalogueController:45,47`, `RxSearchDrugController:106`; redirect to `/securityError` in
  `DbTicklerAddController:149` and both tickler lists (:110); a header in `RxWriteToEncounterController:147,197`; 401 in `MsgWriteToEncounterController:137,156`.
- **A right for the patient beside the general one**: all pages of the prescribing module ask both; the general one is declared. `ViewDisplayRxRecord` finds the patient through the drug (400, 404);
  `ViewPrint` has the patient only sometimes.
- **Names Spring would read as a path**: `order[0][column]`, `search[value]` in `TicklerListController:269-275`: read from the request. Numbered boxes: `item<n>` (`MsgTransferPostItems`,
  `MsgAdjustAttachments`), `onOff<n>` (`PreventionManager`). `RxSearchPatientController` keeps request and response in final fields. Tests override `PreventionPrintController.newPdf()` and
  `RxInteractionWarningsController.activeMedications`.

## 5. Duplicate addresses, addresses nothing reaches

**Second names**: one handler for both names each; in `carlosrx` since f8f15dd6a7 (#7579, 28 December), in `rx` older than the path history. The plain name stays.

| pair | which one is used today | result |
|---|---|---|
| `searchAllergy`, `addAllergy`, `deleteFavorite` / `…2` | only `…2` | the plain name |
| `addReaction` / `addReaction2` | both: `ChooseAllergy2.jsp` (rx :159,300,307,328,335; carlosrx :166,305,312,333,340) the first, the dialog the second | `addReaction`, the dialog changes |
| `copyFavorite` / `copyFavorite2` | the first opens the page, the second is the target of its form | `copyFavorite`, `copySelectedFavorites`, `saveFavoriteSharing` |
| `addFavorite2`, `addFavoriteStaticScript`, `addFavoriteWriteScript` | the first; nobody; the retired editor | `addFavorite` |
| `updateFavorite` / `updateFavorite2` | only `…2`, only with `ajaxEditFavorite` | both go, `saveFavorite` |
| `deleteAllergy` / `deleteAllergy2` | only `…2`, with `delete` and `activate` | both go, `inactivateAllergy`, `reactivateAllergy` |
| `stash` / `rxStashDelete` | no true pair: `stash` is the retired editor, `rxStashDelete` the cards of today | both go, `deleteStashCard`, below `/rx` also `editStashCard` |
| `rePrescribe` / `rePrescribe2` | only `…2`, always with an operation | both go, five operations, below `/carlosrx` four (no `rePrescribeDrug`) |

- `ViewSideLinksNoEditFavorites` and `…2` are two different pages: both stay. `/messenger/ImportDemographic` (empty shell of a removed feature) and `/messenger/AddGroup` with `type2=1` (a copy) go.
- Issue **#7034** names only these two of the 54 that go (#5337, comment 6998909604), no constraint against it; what it wants kept is kept (message view, functions for local patients,
  `MessengerGroupManager`, address book, `MessengerAdmin.jsp`). Acceptance point: create and rename groups in the running system, also with a double, invalid and refused name.
- **Drug search by brand, generic or natural name**: the radio buttons are `disabled` in both pages (`rx/SearchDrug3.jsp:992,996,1000`, `carlosrx/SearchDrug.jsp:826,830,834`), only a test asks for
  them. The three branches go; the buttons stay as they are (found, not changed).
- **Nothing reaches it**, functions of their own, stay with right and method declared (searched in `src`, `scripts`, `docs`, `debian`): the five of #5340 (`docs/rx/release-2026.08-recovery.md:105`)
  and their copies: `ViewInteractionDisplay`, `ViewSideLinksEditFavorites2` (only `carlosrx` uses it), `ViewSideLinksNoEditFavorites` and `…2`, `ViewTopLinks`; `ViewCompleteMedRec`
  (`completeMedRec()`, `rx/SearchDrug3.jsp:800`, `carlosrx/SearchDrug.jsp:686`, never called), `ViewUpdateHiddenResources` (`showHiddenRes()`, `rx-card-resources.jspf:6`, too), `/rx/prescribing`,
  `/carlosrx/prescribing` (933d8446d5; only two browser checks), `/PrinterList`, `/tickler/AddTickler` (finding 277 of `docs/ui-tests/app-findings-log.md`), `/tickler/ViewIndex`,
  `/messenger/Transfer/SelectItems` and `PostItems` (only two browser checks), `/searchProfessionalSpecialist`, `/messenger/RenameGroup` (new name).
- **Service methods without a caller afterwards**: `RxStashSaveService.validateStashForDirectPersist:183` and `validateRenderedStash:148` (only tests call them),
  `MessengerGroupManager.replaceGroupMembers:438`. `messenger/data/MsgAddressBook` has none today.
- **Script functions without a caller**, removed with the two forms and the addresses they name: `share/javascript/rx.js` `customWarning:62`, `submitPending:146`, `reprint:160`, `RePrescribe:167`,
  `Delete:190`, `carlosrx/js/rx.js:108,122,129,152`, `represcribeOnLoad` (`SearchDrug3.jsp:735`, `SearchDrug.jsp:633`).

## 6. Defects

**Broken since the renaming of the classes, can be repaired at once**: `scripts/gap-provider-messenger-write-to-encounter-playwright-checks.js:49,73` looks for the audit text
`MsgWriteToEncounterController`; the class writes on purpose `MsgWriteToEncounter2Action` (`MsgWriteToEncounterController:188`). The check fails at :116 and its clean-up leaves rows. Right: the old
text in both lines. I found no other check with this mistake.

**To be repaired in the code phase**, each with a test and a line in the list of changes (read, not run: the test comes first)
- 500 after a saved prevention: `prevention/review.jsp:284` calls `isHistorical`, and `toInstant()` (:1068-1069) is refused by `java.sql.Date`. The wrong class is the time of the MESSAGE, not
  the date of the prevention: `AbstractFhirMessageBuilder:137` makes it with the `java.sql.Date` of its import (:31). So the page fails for everybody who reaches it
  (`AddPreventionController:455-490`), also for a missing date, which it asks about only at :294. `DhirReviewJspBrowserIntegrationTest:94,102` uses `java.util.Date` and sees nothing. Right:
  `java.util.Date` in the builder; the page asks for the missing date first and reads both dates by `getTime()` in a method of a class; tests with `java.util.Date`, `java.sql.Date`,
  `java.sql.Timestamp`, no date, and the message of the real builder.
- The allergy search on its own page finds nothing: `RxSearchAllergyController:244-252` with four boxes without a value in `rx/ChooseAllergy2.jsp:229-232`, `carlosrx/ChooseAllergy2.jsp:234-237`.
- **CARLOS Rx has no firewall exclusions** (section 3): a provider who opted in (`carlosrx.enabled`, off by default) can get a 403 for ordinary clinical text.
- `AddPreventionController:199` compares the button with the English text "Save & Submit", which is translated in es, fr, pl and pt_BR: there it would only save. Solved by the address.
- `MsgMessengerAdminController:303-336`: a request to take somebody out of ONE group that lost its field `group` takes him out of ALL groups; without `member` it deletes the group. Right: 400.
- `DbTicklerMainController:135`, `DbTicklerDemoMainController:133`: a request without a known `submit_form` reactivates every ticked task, also completed and deleted ones. Ends with the addresses,
  like the blank 200 for an unknown value (`RxWriteScriptController:264`, `RxShowAllergyController:211`) and the 500 of `/addFavorite2` without `parameterValue`.
- `RxReasonController`: a POST without a known `method` files a reason: 405 afterwards. `/tickler/AddTickler` takes POST only.
- `MsgViewMessageByPositionController:166-176`: `orderBy=status`, `linked` or an unknown value sorts by a column that this query does not have, an empty one fails in `charAt(0)`: 500 (the only caller,
  `casemgmt/navigation.jsp:165`, sends `!date`) → sort by date. What the analysers report there (java:S2077, the only one for this module) is wrong: the text comes from the fixed list of
  `MsgDisplayMessagesBean.getOrderBy:463` → `NOSONAR` with this reason.
- 500 for an unreadable number → 400: `ProfessionalSpecialistController:116`. `RxDeleteRxController:530`
  writes "Discontinued comment: null" into the chart when no comment was given.
- `RxRxPageSizeInfoController:93-99`: each opening of the prescribing page puts the paper size into the session here and gets the whole print window back, which nobody reads → 204.
- Unused, goes: the patient's name and four values of `ForwardDemographicTicklerController:107-130`, a field and `p()` in `RxChoosePatientController`, five collaborators
  (`AddPreventionController:96-100`), `ProfessionalSpecialistController.execute:73-95` (no address).

**Found, not changed**
- **Remove the retired editor**: page (2,218 lines), script (645), `LegacySigPreviewService` (822), `RxWriteScriptForm`, its two addresses, and `reconcileRetiredSave` when no old form can be open any
  more. Read or named by `rx-legacy-editor-form.test.js`, `RxLegacyUnitParityUnitTest`, `RxAddFavoriteJspRegressionTest:50`, `RxDrugInfoLinkJspRegressionTest:67`,
  `RxDoseTextJspRegressionUnitTest:56,57,102`, `RxPatientLinkJspRegressionUnitTest:75,411,426`, `StagedSigStateMachineUnitTest`, `renal-dosing-refresh.test.js:94`,
  `xss-issue-3056-encoding.test.js:195`, `rx-drug-info.test.js:9`, `rx-limited-use-code-persistence.test.js:17`, `jsp-raw-scriptlet-baseline.txt:649`, `debian/copyright:511,520,531,549,594`,
  `NOTICE.md:89`, `docs/sig-parser.md:498,499,591,597`, `docs/rx/prescribing-quantity-calculation.md:70,80`.
- No firewall exclusion in either directory: `propertyValue` of `writeScriptUpdateProperty`, `text` of `writeScriptNewDrug`, `term` of `writeScriptSuggestInstructions` (finding 346 of the log).
- A card takes a course of up to nine digits and stores no end date beyond the year 9999 (`RxPrescriptionData.calcEndDate:2052`, `RxWriteScriptController:1877`); only the old form refused it.
- `messenger/config/MessengerAdmin.jsp:41` (comment) promises renaming of groups, no control offers it. The discontinue dialog sends `drugSpecial`, which nobody reads.
- JSPs that write to the database behind a handler that is POST only: `completeMedRec.jsp`, `setDefaultAddr.jsp`, `updateHiddenResources.jsp` (both directories). The guard for faxes in the browser
  checks does not know `/carlosrx/createcustomedpdf` (`web.xml:830`); no check faxes from there today.

**Pages of others that I change** (my addresses): `administration/leftNav.jspf:600` (`method=view`), `:698` (`method=fetch`), `admin/updateDrugref.jsp:108-115`,
`form/formRhImmuneGlobulin.jsp:612-622,672` (deletes an injection → `/prevention/DeletePrevention`). **Pages of mine that others change** (compared with their tables, no line twice): `admin` the
profile view in both prescribing pages, `chart` the notes in both tickler lists, `rx-timeline-graphs.jspf:19` and `prevention/index.jsp:819`, `demographic` both `prescribe.jsp`, `msgSearchDemo.jsp`,
`ticklerAdd.jsp:759,770`, `documents` both tickler lists, `ticklerAttachmentsDialog.jspf:74` and the form of both `Preview2.jsp` (rx :430, carlosrx :463).

## 7. Next portion: allergies

The patch `rx-3-allergies-draft.patch` has all Java classes and seven test classes and takes the old ones away. Pages, scripts, list tests and tables are still to be done; everything goes into one commit, because old and new
declare the same addresses.

| address (both directories) | method, right | handler of `RxAllergyController` |
|---|---|---|
| `/rx/showAllergy`, `/carlosrx/allergies` | GET, `_allergy` r | `showAllergies`, `showAllergiesInCarlosRx` |
| `inactivateAllergy`, `reactivateAllergy` | POST, `_allergy` u | same names; field `ID` |
| `checkDrugAllergies` | POST, `_allergy` r | JSON, `Cache-Control: no-store`; fields `demographicNo`, `atcCode`, `din` |
| `searchAllergy` | GET, POST, `_allergy` r | `searchAllergens` |
| `addReaction` | POST, `_rx` w | `showReactionForm` |
| `addAllergy` | POST, `_allergy` w | `addAllergy` |

Go: `deleteAllergy`, `deleteAllergy2`, `addAllergy2`, `addReaction2`, `searchAllergy2`, and `method=reorder` of the list (no sender). `CarlosRxAllergyWrite` (the guard against merged charts) stays.

**Pages**
- `rx|carlosrx/ChooseAllergy2.jsp`: the links to `addReaction2` and the form `searchAllergy2`; the boxes `type1`…`type4` need `value="true"` (today the page finds nothing: test first, own `fix` commit). The results are read from
  `allergens` (null = DrugRef cannot be asked, 503): `allergens.byCategory[type]`, `allergens.byName`, `allergens.classes.byBrand[…]` with `id` and `name`, `allergens.classes.complete`. `fn:escapeXml` there becomes `carlos:forHtmlAttribute`.
- `rx|carlosrx/AddReaction2.jsp`: `type` is a number, `allergyToArchive` an `Integer` or null; the allergy comes from `RxAllergyService.getAllergy(patient, id)`; the form posts to `addAllergy`.
- `rx|carlosrx/ShowAllergies2.jsp`, `carlosrx/allergyRecords.jspf`: today one address and a word (`activate`, `delete`) in the element id or in `data-params`; new `data-url` and `data-params="ID=…&demographicNo=…"`, keep the class
  `deleteAllergyLink` (eight checks use it). The script reloads the list when the address contains `deleteAllergy`: compare with the target of the request instead. The search is sent as a plain form (`form.serialize()`) instead of `jsonData`.
- `share/javascript/rx-allergy-dialog.js:113-117,411` and `carlosrx/js/rx-allergy-dialog.js:113-115,406,479`: the table that chooses the error text for each address; the region `allergyChangeStatus` must know both new status addresses.
- Drug check: `rx/SearchDrug3.jsp:1756-1787`, `carlosrx/SearchDrug.jsp:1641-1665`: new address, without `method`, `id`, `rand`. Keep the function names and exactly one `<%=demoNo%>` in the function: script tests cut it out.
  `scripts/allergy-rx-alert-playwright-checks.js:601-611` takes the number of the card from the posted data: take it from the table id `alleg_tbl_<id>`.

**Checks and tests** that name the old addresses: `scripts/rx-allergy-dialog.test.js`, `carlosrx-allergy-regression.test.js`, `carlosrx-module.test.js:103`, `allergy-alerts.test.js`, `carlosrx-save-checks.test.js`,
`typed-text-request-encoding.test.js:85-88`, `rx-patient-context.test.js`, `mutation-replay-tokens.test.js`, all `allergy-*-playwright-checks.js`, `audit-log-chart-modules`, `concurrency-allergy-amend`, `double-submit-chart-adds`,
`rx-prescription-lifecycle:165,185`, `lib/mutation-families.js`, `lib/authz-read-routes.js`, `lib/waf-corpus-rows.js`, `playwright-suite.json`.
Old test classes to delete (their cases are in the draft): `RxAddAllergyControllerUnitTest`, `RxDeleteAllergyControllerUnitTest`, `RxShowAllergyControllerTest`, `RxSearchAllergyControllerUnitTest`, `RxAddReactionControllerUnitTest`,
`RxPatientDataAllergyOwnershipUnitTest`. To adapt: `RxAllergyCsrfJspRegressionTest`, `RxPatientWriteAuthorizationUnitTest:163,173,428,640-643,678`, `RxPatientLinkJspRegressionUnitTest`, `ReturnedOutcomesUnitTest` (rows
`RxAddAllergyController#…`), `ClinicalProseWafExclusionRegressionTest:167`, `MutatorActionGetRejectionContractUnitTest:837-842,872-875,1170-1174,1594-1604`, `RxPageOutputEncodingJspIntegrationTest:370`.

Comments that name the old classes: `RxDrugData:686`, `CdsExportAllergyMapper:215,325,353,358` and its test `:224,245,273,357`, `docs/cds-export.md:3710,3759-3764`, `scripts/playwright-suite.json:202,11943`,
three `allergy-*-playwright-checks.js`, `concurrency-allergy-amend`, `cds-export-patient-sections`. The mapper is a reviewed class: its new checksum and a review note go into `docs/cds-spec-review.json`.

**Answers that change** (each needs a line in the list of changes and in the recordings of intended differences)
- Reaction form without a readable `type`: 400. Saving: unreadable `formDemographicNo` 400 (was 403), `allergyToArchive` 0 or less 403 (was 400), the word `null` as a number 400.
- `X-Allergy-Invalid-Field` also names `atc` and `saveToken`; both dialogs already show their general text for a name they do not know.
- Drug check: missing or unreadable patient 400; the JSON always has all fields (`results`, `additionalMatches`, `unchecked`, `checkComplete`, `checkFailed`, `disabled`) and no `id`; `share/javascript/allergy-alerts.js:23-42` reads them as true/false.
- Firewall: `addAllergy` of both directories takes the place of `addAllergy2` in rules 1113 and 1099 (the text of the reaction is sent there).

## 8. Classes at the end

A controller is one feature of the module, not one page; about 600 lines or 15 handlers at most; no controller calls another. Classes that stay in `prescript.pageUtil` keep the prefix `Rx`, new ones in `prescript.web` have none, services
are in `prescript.service`. Below `/rx/` and `/carlosrx/` a page has two small handlers, `showX` and `showXInCarlosRx`, that share a private method; an operation without a page has both addresses in one mapping.

| class | what it takes |
|---|---|
| `RxPharmacyController`, `DrugRefUpdateController` | done |
| `RxAllergyController` | the draft |
| `FavoriteDrugController` (`prescript.web`) | the editor of the favourites and its side lists (four pages in each directory: `ViewEditFavorites2`, `ViewSideLinksEditFavorites2`, `ViewSideLinksNoEditFavorites2`, `ViewSideLinksNoEditFavorites`), `addFavorite`, use, `saveFavorite`, `deleteFavorite` |
| a controller for copying favourites | `copyFavorite`, `copySelectedFavorites`, `saveFavoriteSharing` |
| `RxFavoriteGroupsController` | the page and six changes that hand their work to one private method; the lines of `/rx|carlosrx/favoriteGroups` in `HttpMethodGuardFilter` go with it |
| `RxStashController` | the cards on the page: new drug, custom drug, note, show, `deleteStashCard`, `editStashCard` (retired editor only), clear, `clearPending`; here belong `setRenderedCards` and `stageNewCard`, in a service that the others use |
| `RxWriteScriptController` | `/rx/writeScript`, the answer to an old form, the changes of a card, the preview of the retired editor |
| a controller for saving | `writeScriptSaveAllDrugs` with its receipts |
| a controller for instructions used before | the look-ups of the directions |
| `RxRePrescribeController` | the four operations that put saved drugs onto the page, and the two for the list of renewals |
| a controller for the saved drugs of a patient | `deleteDrug`, `discontinueDrug`, `reorderDrug`, `hideCpp`, long-term status, the editor of the drug form (`ViewUpdateForm`) |
| `RxReasonController` | page, `addDrugReason`, `archiveDrugReason` |
| `RxViewScriptController` | the printed prescription, `viewScriptWithStamp`, `reprintPrescription`, `GetRxPageSizeInfo` |
| `RxSearchDrugController` | results page and two JSON answers |

`RxHideCppController` and `RxReorderController` have the same block (check the patient, `RxProfileUpdate.applyUnlessStaged`, 409 with the header `X-Carlos-Rx-Review: staged-renewal`): one private method. The grouping of the one-page classes makes
`DrugProfileController`, `DrugInformationController` and `PrescriberSettingController` in `prescript.web`; it must not touch the classes of this table.

## 9. What was not looked at

- For the parts that are not done yet nothing was run: no test, browser, firewall or database; everything comes from reading, the unreachable part of `RxWriteScriptController` and the sizes of its parts from a script. The order of
  refusals for a user without the right was not compared with the recordings.
- Services, DAOs and the direction parser only where a finding needed them; of the JSPs only calls, forms and scripts; browser checks were searched for addresses and guards, not read as a whole; the
  classes without operations (about 60) only at constructor, fields, handler and answers.
- History only by path; the `rx` files begin there on 30 May 2026 (5a3aa7b832). Outside callers only through issue #7034 and the documents in the repository.
