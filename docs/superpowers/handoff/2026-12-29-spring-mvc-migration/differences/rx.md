# rx: prescriptions, favourites, allergies, pharmacies, drug database

Form of `differences.md`. "Before" is the Struts version unless something else is said. Classes are named without `Controller`; pages lie below `src/main/webapp/WEB-INF/jsp`.
"Both directories" means that the same is true below `/rx/` and `/carlosrx/`.

- rx-1 Pharmacies (`RxPharmacy`), both directories. Each operation has its own address, `managePharmacy` is the list and nothing else.
  - `pharmacyDetails` for a pharmacy that does not exist: before an empty 200, now 404. Missing or unreadable number: before an empty 200, a 0 as the number of patients, or 500, now 400.
  - `addPharmacy` answers the stored pharmacy, as `savePharmacy` does; before `{"success":true}`. `unlinkPharmacy` answers the number of the link as a number, not as a text. The pages read neither.
  - A change that fails: the 500 page with an incident number; before 500 with the JSON `INCOMPLETE_PHARMACY_UPDATE`. The user reads the same message, because the page shows its own text for any failure.
  - Deleting a pharmacy takes it off the lists of its patients one by one, as before, and then deletes it together with the links of those who have chosen it meanwhile.
    After a failure the pharmacy is still active and in the list, for fewer patients, and the same button goes on. This deletion leaves no link to the pharmacy; before, one that was added meanwhile stayed.
    No patient keeps the pharmacy, also not one who had it twice in the list, and the places of the others have no gap; before, a gap could stay if a list already had one.
    A patient who had taken the pharmacy off earlier is left out, and taking off a pharmacy that is not in the list takes nothing off (the places of the others are counted anew); before, both wrote the error "UNKNOWN PHARMACY TO UNLINK" to the log (finding 139, issue 4542).
  - Every change of the pharmacies of a patient (add, move, take off, delete for all, and the two writes of `PharmacyManager`) locks the row of the patient first and reads the list only then (READ COMMITTED).
    Two users no longer undo each other's change, and a pharmacy that two add at the same moment is stored once; before, whole rows from before the other change were written back, or one of the two got an error.
    Whoever changes something of a patient while a pharmacy is deleted waits for that one patient at most, not for the end of the deletion.
    Measured on MariaDB 11.8.8 with 1,000 patients, on a machine under eight times its load: the longest wait of another user was 0.2 to 0.5 seconds, with the steps of before 0.2. The deletion took 38 to 154 seconds, with the steps of before 45 to 75.
  - `setPreferredPharmacy` for a pharmacy that does not exist: before 500, and the patient had a link to nothing; now 404, and nothing is stored. The page shows "request refused" instead of "incomplete".
  - `setPreferredPharmacy` for a pharmacy that another user has deleted since the page was opened: before 200, and the patient had the deleted pharmacy; now the same 404.
    A patient who uses such a pharmacy already can still move it and take it off.
    `PharmacyManager.addPharmacy`, which no page and no client program calls, refuses the same.
  - `setPreferredPharmacy` for a patient who does not exist: before 200, and a link of nobody; now 404, and nothing is stored.
  - The firewall lets the notes of a pharmacy through in both directories (rule 1115); before only below `/rx/`.
  Tests: `RxPharmacyControllerUnitTest`, `RxPharmacyServiceUnitTest`, `RxPharmacyDaoTransactionIntegrationTest` (H2, and MariaDB in the job "mariadb-dao-tests"), `RxPharmacyListJspIntegrationTest`, `PharmacyInfoDaoIntegrationTest`. Recordings: the stories `rx`, `carlosrx` and `more` send the old forms, which are refused.
- rx-2 Drug database (`DrugRefUpdate`): `/rx/startDrugrefUpdate`, `/rx/drugrefUpdateStatus`, `drugrefVersion` in both directories. State and version are asked with GET, the start takes POST only.
  Without the right: the 403 page, before the 500 page. The question for the last update alone (no `method`) is gone, no page asked it.
  Tests: `DrugRefUpdateControllerUnitTest`, `DrugRefUpdateServiceUnitTest`, `scripts/drugref-ui-state.test.js`. Recordings: none, the stories leave DrugRef out.
- rx-3 Allergies (`RxAllergy`), both directories. Each operation has its own address; the list is `showAllergy`, below `/carlosrx/` it is `allergies`.
  - `checkDrugAllergies` answers the warnings when a drug is prescribed. It gets the patient, the ATC code and the DIN and nothing else. The answer has always the same fields and no longer repeats the number of the card.
    Without a readable patient: 400, before 403 or an empty answer.
  - `inactivateAllergy` and `reactivateAllergy` change the status and the date of the last change of the row alone; before, the whole row was written back as it had been read. An unreadable number: 400.
  - `searchAllergy` gets the fields of the form, before one JSON text. Without a search text: 400. The four boxes send `true`.
  - `addReaction` asks for `_allergy` w, as on release/2026.08 and as the save after it does; before, for `_rx` w.
  - `addReaction` without a readable type: 400; before, the form came with an empty type.
  - `addAllergy`: unreadable `formDemographicNo` 400 (before 403); `allergyToArchive` of an allergy that the patient does not have 403, also for 0 and less (before 400). `X-Allergy-Invalid-Field` names `atc` and `saveToken` as well.
  - An allergy and its start date are stored together or not at all.
  - An allergy that is added stores who entered it. Before, that stayed empty, also in the answer of the SOAP service. An amendment keeps the provider of the original, also an empty one; stored rows are not changed.
  - The firewall lets the text of a reaction through in both directories (rules 1113 and 1099); before only below `/rx/`.
  Tests: `RxAllergyControllerUnitTest`, `RxAllergyFormUnitTest`, `AllergyComposerUnitTest`, `RxAllergyServiceUnitTest`, `RxAllergyWarningServiceUnitTest`, `AllergenSearchServiceUnitTest`, `AllergyDaoIntegrationTest`,
  `scripts/rx-allergy-dialog.test.js`, `scripts/carlosrx-allergy-regression.test.js`, `scripts/typed-text-request-encoding.test.js`. Recordings: the stories `rx` and `carlosrx` send the old forms, which are refused.
- rx-4 Messages (`MessageList`, `Message`). Each button has its own address; `/messenger/ViewMessage` shows a message, `/messenger/DisplayMessages` a mailbox, `/messenger/DisplayDemographicMessages` the messages of a patient, and nothing else.
  - Archiving, marking and taking back messages: a number that cannot be read is refused with 400 and nothing is changed; before, it was counted as "not changed" and the others were changed. The page sends only numbers of its list.
  - `/messenger/DeleteMessage` and `/messenger/ReDisplayMessages` lead back to a mailbox (rx-23). With `boxType=3` that is the list of a patient: a role without the right to read patients (`_demographic`) gets 404 and nothing is changed, as on the
    way to this list; before, the message was changed and the list shown.
  - `/messenger/ReDisplayMessages` without a messenger session: before the sign-in page, now it works. With the session of another user: before 403, now the messages of the signed-in user.
  - `/messenger/LinkMessageToDemographic` links and shows the message again with a redirect, so a reload does not link once more. Without a patient: 400; before, the page came back without a word.
  - `/messenger/ViewMessage` with an unreadable `messageID`: 400, before the mailbox. A number that is missing, 0 or below still opens the mailbox.
  - A message that is the first thing opened after signing in: its attachments and "Reply" work; before, their windows showed the sign-in page.
  - `/messenger/ViewMessageByPosition` works for each order of the list; before, 500 for the orders "linked" and for unknown ones. An unreadable position: 400, before the first message. The address of the message no longer repeats the position.
  - A failed change of one of several messages is logged with its number and the type of the failure.
  Tests: `MessageListControllerUnitTest`, `MessageControllerUnitTest`, `MsgSavedMessageAuthorizationUnitTest`, `MsgSessionBeanResolverUnitTest`, `PatientMessagePositionIntegrationTest`, `MessagingManagerUnitTest`,
  `MessengerDemographicManagerImplUnitTest`, `scripts/messenger-view-message-body.test.js`, `scripts/messenger-mailbox-navigation.test.js`. Recordings: the stories that press a button of the messenger send the old forms, which are refused.
- rx-5 Attachments of a message (`MsgAttachPDF`): the preview of one item is `/messenger/PreviewChartItem`; `/messenger/Doc2PDF` attaches the ticked items and nothing else.
  A failed rendering is logged with the types and places of the failure, before with its text.
  Opening an attachment (`MessageAttachment`): an unreadable number of the message is refused with 400, before 404.
  Tests: `MsgAttachPDFControllerUnitTest`, `MsgAttachmentRefusalIntegrationTest`, `MessageAttachmentControllerUnitTest`, `MessengerJspRouteMigrationTest`.
- rx-6 Defects that are older than the pages in their present form:
  - The page below `/rx/` says "could not be reactivated" when an allergy could not be reactivated, before "could not be inactivated". Test: `scripts/rx-allergy-dialog.test.js`.
  - `allergies.flat_results=true` shows the allergens found as one list in the order of their names. The page asked a variable that nothing sets, so the setting did nothing. As in OSCAR 19, the
    list has one entry for each name; the groups by kind stay the default. Tests: `RxAllergyControllerUnitTest`, `RxPageOutputEncodingJspIntegrationTest`.

- rx-7 Ticklers: the lists and the two windows that change ticklers.
  - Complete and Delete have addresses of their own: `/tickler/CompleteTicklers`, `/tickler/DeleteTicklers` for the list of a provider, `/tickler/CompletePatientTicklers`, `/tickler/DeletePatientTicklers` for the list of a patient.
  - `/tickler/EditTickler` locks the tickler in the database before it reads it, for every form; before, only for a form that says which state it showed. So two forms that arrive together no longer write over each other half by half.
  - `/tickler/EditTickler` and `/tickler/EditTicklerTextSuggest` answer a form with a missing or unreadable field with 400; before, the page of the refusal came with 200. The same for a tickler that does not exist or whose record is incomplete.
  - A failure while storing shows the page for errors with its incident number (500) and is logged there; before, a page without a reason (200).
  - The two lists of ready texts are stored together or not at all; before, the texts up to the failure stayed. For a stored text only the column `active` is written.
  - The parameter `method` is not read any more. A number of a tickler, a status or a priority that cannot be read is refused before the right for the patient is asked.
  Tests: `TicklerStatusControllerUnitTest`, `TicklerRenderedStatusUnitTest`, `EditTicklerControllerUnitTest`, `EditTicklerTextSuggestControllerUnitTest`, `TicklerEditServiceIntegrationTest`, `TicklerTextSuggestServiceIntegrationTest`,
  `TicklerTextSuggestDaoIntegrationTest`, `scripts/tickler-confirmation.test.js`, `scripts/tickler-delete-confirmation.test.js`. Recordings: the stories that press Complete or Delete send the old forms, which find no address.
- rx-8 Preventions: the window of a prevention, the vaccine catalogue and the settings.
  - "Save & Submit" and "Delete" have addresses of their own: `/prevention/AddPreventionAndSubmit`, `/prevention/DeletePrevention`. `/prevention/AddPrevention` saves and nothing else, and answers a form that names one of the
    other buttons with 400. Before, the button was known by its English text, so in the four other languages "Save & Submit" only saved.
  - Deleting needs the number of the record and the patient; before, also a date. The RH form sends these and the type.
  - A record that is changed or deleted is locked in the database before it is read. The record, its details, the mark on the old record and the workflow of an RH injection are stored together or not at all.
  - The details that are stored are a closed list; the names are the same as before.
  - A failed save is logged with the types and places of the failure, before with its text.
  - The two settings pages store with POST at addresses of their own and come back through a redirect, so a reload does not store again; before, the page stored while it was drawn. A switch or a selection that cannot be read: 400.
    Settings that somebody else has changed since the page was shown: 409 as before. The hidden types of the list are stored in one transaction.
  - `/prevention/FindVaccines` and `/prevention/FindVaccineLots` replace `/cvc`. Without a session: the answer of every address, before a JSON text of their own.
  Tests: `PreventionRecordControllerUnitTest`, `PreventionRecordServiceIntegrationTest`, `DhirReviewServiceUnitTest`, `PreventionPageControllerUnitTest`, `PreventionSettingsControllerUnitTest`,
  `VaccineCatalogueControllerUnitTest`, `RhWorkflowPagesRegressionUnitTest`, `ClinicalProseWafExclusionRegressionTest`, `scripts/prevention-form-links.test.js`, `scripts/prevention-h1n1-options.test.js`.
  Recordings: the stories that press Delete or save a setting send the old forms, which are refused.
- rx-9 Review of phone numbers (`PhoneReview`): "Mark as seen" is `/admin/phoneReviewMarkSeen`; `/admin/phoneReview` shows the lists. An unknown name of a list and a number of a clinic that cannot be read are refused with 400 before anything is read. An unknown `method` shows the lists and an empty `page` or `list` counts as not given; before, both were refused with 400.
  Tests: `PhoneReviewControllerUnitTest`, `PhoneReviewViewModelAssemblerUnitTest`, `scripts/phone-numbers-playwright-checks.js`. Recordings: none press the button.
- Defects that are older than the migration, prescriptions and messages:
  - The notes of a printed prescription and the form of a stored drug are saved only when the request says what the user has read (`originalVersion`, `originalComment` or `originalCommentHash`), 400 without it; before, such a request wrote over
    a change that somebody else had just made. The pages of CARLOS always send it. Two pages below `WEB-INF` that no address showed (`rx/AddRxComment.jsp`, `carlosrx/AddRxComment.jsp`) and the write without the comparison are gone.
    Tests: `SavedPrescriptionNotesUnitTest`, `DrugRecordControllerUnitTest`.
  - A drug that is discontinued without a comment gets an empty comment in the note of the chart, before "Discontinued comment: null". The page always sends the field. Test: `RxSavedDrugControllerUnitTest`.
  - A recipient of a message who is named with place and group (`999998-1-145-7`) keeps the place; before, only the group was read and the place was 0. Test: `ContactIdentifierUnitTest`.
  - "All messages" below the messages of a patient leads to all messages of this patient, before to the mailbox of the user. Test: `scripts/messenger-mailbox-navigation.test.js`.
  - `/rx/RxReason`, `/carlosrx/RxReason`: a POST that names neither `addDrugReason` nor `archiveReason` is refused with 400; before, it filed a reason for the drug. Test: `RxPatientWriteAuthorizationUnitTest`.
  - A course whose end lies after the year 9999 (more than about 2.9 million days) is refused at the card with the message for a wrong duration or a wrong number of repeats; before, the drug was stored without an end date and nothing said so.
    Still open: a course that ends after the year 9999 because of a typed quantity, a changed dose or frequency, or the text of the directions is stored without an end date, as before. Test: `RxWriteScriptControllerCardCorrectionUnitTest`.
  - `/rx/WriteScript`, `/carlosrx/WriteScript` with an unknown `parameterValue`: 400, before an empty 200. Test: `RxWriteScriptControllerWriteIsolationUnitTest`.
  - The two pages that search for a drug (`rx/SearchDrug3.jsp`, `carlosrx/SearchDrug.jsp`) end after they have sent the user away: to `acctLocked.html` when the prescriptions of the patient are locked, to `error.html` when they are not open.
    Before, the page was still put together, with all its queries, and thrown away. Test: `RxPageOutputEncodingJspIntegrationTest`.
- rx-10 The prescribing page (`RxStashController`, `RxWriteScriptController`, `RxSavePrescriptionController`, `RxInstructionController`, `RxRenewalListController`, `RxSavedDrugController`, `RxRetiredEditorController`).
  - Each operation that `parameterValue` and `action` chose at `/rx/WriteScript`, `/rx/UpdateScript`, `/rx/search`, `/rx/stash`, `/rx/rxStashDelete` and the same below `/carlosrx/` has an address of its own; `moved-operations.tsv` lists them.
    Rights, HTTP methods, checks of the patient and of the version of a card, refusals and what is stored are the same.
    The list of renewals, the earlier directions, the preview of the quantity and the edit of a card have no address below `/carlosrx/`: nothing called them there.
  - `GET /rx/writeScript?action=update` shows the prescribing page; before, it was refused with 405. A POST with neither `action` nor `parameterValue` is refused with 400; before, it showed the page. Nothing sends either.
  - A custom drug or a note that cannot become a card shows the notice that a drug shows in this case ("could not be loaded"); before, the place of the card stayed empty without a word.
  - Taking a card away in the retired editor (`rx/WriteScript.jsp`) goes to `/rx/deleteStashCard` like the X of a card. A patient without an open page: 409, before `error.html`.
  - A changed mark for long-term medication is one transaction of `RxSavedDrugService`, as before of the controller: the copy is written, then the original is archived, and a failure leaves only the original.
  Tests: `RxStashControllerUnitTest`, `RxStashControllerNewCardUnitTest`, `RxWriteScriptControllerCardCorrectionUnitTest`, `RxWriteScriptControllerWriteIsolationUnitTest`, `RxWriteScriptControllerIntegrationTest`, `RxInstructionControllerUnitTest`,
  `RxSubmittedCardsValidatorCustomNoteUnitTest`, `RxSavedDrugServiceIntegrationTest`, `RxPatientWriteAuthorizationUnitTest`, `RxRepeatedPatientBindingIntegrationTest`, the script tests named `rx-*` and `carlosrx-*`.
  Recordings: the stories that prescribe send the old forms, which find no address.
- Defect that is older than the migration, CARLOS Rx: the firewall lets clinical text through below `/carlosrx/` as well: the notes of a prescription, the text for the chart, the reason for discontinuing a drug, favourites, reasons for a
  prescription, and the text of a printed or faxed prescription (rules 1099, 1110-1112, 1114, 1147-1149, 1197). Before, ordinary wording was refused with 403 there. Tests: `ClinicalProseWafExclusionRegressionTest`, `scripts/waf/check-clinical-policy.py`.
- Defect that is older than the migration (DEF-190), both prescribing pages: the firewall lets clinical text through in the name of a drug picked in the search (`writeScriptNewDrug`, `text`), in a field of a card (`writeScriptUpdateProperty`,
  `propertyValue`) and in the directions for which earlier ones are suggested (`writeScriptSuggestInstructions`, `term`): rules 1191-1193, one field each, POST only. Every other field of these addresses is read as before. Tests: the same two.
- rx-11 The pages about the drugs of a patient, the information about a drug and what the session keeps for the prescriber (`DrugProfileController`, `DrugInformationController`, `PrescriberSettingController`,
  `RxInteractionWarningsController`). Addresses, rights, pages and the checks of the patient are the same.
  - Pages that only read take GET, as every caller sends it. The time line takes POST too, for its own form, and so do the two addresses without a caller in CARLOS (`ViewTopLinks`, `ViewInteractionDisplay`).
  - `/rx/GetRxPageSizeInfo` and the same below `/carlosrx/`: POST only; the pages send nothing else.
  - `/rx/ViewCompleteMedRec`, `/rx/ViewSetDefaultAddr`, `/rx/ViewUpdateHiddenResources` and the same below `/carlosrx/` answer 204 instead of a blank page with 200. Nobody reads the answer.
  - A completed medication reconciliation is stored by a service (`MedicationReconciliationService`), before by a page, and is in the audit log like every other measurement.
  Tests: `DrugProfileControllerUnitTest`, `DrugInformationControllerUnitTest`, `PrescriberSettingControllerUnitTest`, `RxRequestedPatientAccessUnitTest`, `MedicationReconciliationServiceUnitTest`, `RxInteractionWarningsControllerUnitTest`.
- rx-12 One saved drug (`RxSavedDrugController`, `RxSavedDrugService`, `DrugRecordController`, and `clearShownCards` of `RxStashController`).
  - Deleting, discontinuing, hiding a drug in the chart and moving it in the list are one transaction each. Discontinue stores the drug, the note and the link between them together, as before; the text and all fields of the note are the same.
  - Hiding and moving change one column of the row. Before, the whole row was written back as it had been read, so the position, the two marks that hide a drug and the date of its last change could be overwritten with older ones. A drug that was discontinued at the same moment could not come back: the version column of `Drug` refused that write.
  - Two drugs that change places: both rows or none. If somebody else has moved one of them meanwhile, the answer is 409 and the list says that it was not changed; before, both got the same place.
  - `deleteDrug` and `clearStash` answer 204. `clearStash` sent the whole prescribing page, which no caller read.
  - A failure of the database while a drug is deleted: the page of the error with an incident number and status 500, before an empty 500.
  Tests: `RxSavedDrugControllerUnitTest`, `DrugRecordControllerUnitTest`, `RxSavedDrugServiceIntegrationTest`, `RxDiscontinueTransactionIntegrationTest`, `RxStashWriteIsolationUnitTest`.
- rx-13 Finding a patient and opening the prescribing page (`PatientSelectionController`). Addresses, rights, pages and the checks of the patient are the same.
  - The search takes POST only, as its form sends it: a surname in an address would stand in the access log. The pages that only show something take GET only; no page and no check sends them a POST.
  Tests: `PatientSelectionControllerUnitTest`, `RxRequestedPatientAccessUnitTest`, `RxRepeatedPatientBindingIntegrationTest`.
- rx-14 The reasons for a drug (`DrugReasonController`, `DrugReasonService`).
  - The window stays at `/rx/RxReason` and `/carlosrx/RxReason` and takes GET only. A reason is filed with `/rx/addDrugReason` and archived with `/rx/archiveDrugReason`, the same below `/carlosrx/`; both take POST only. A window that was open during the update gets 400 or 405 when it is sent, and nothing is stored.
  - A reason that cannot be stored gives the failure page. Before, the window closed as after a success and the audit log named a reason that did not exist.
  - Two clicks on Save file one reason: the drug is locked while the code is looked up and the reason is stored.
  - A reason that is archived already keeps its first explanation, and no second entry goes to the audit log.
  - A missing or unreadable number of a drug or a reason is 400, before 403.
  Tests: `DrugReasonControllerUnitTest`, `DrugReasonServiceIntegrationTest`, `RxPatientWriteAuthorizationUnitTest`, `RxAuditRowContentUnitTest`.
- rx-15 The printed prescription (`PrintedPrescriptionController`, `SavedPrescriptionController`, `PrintedPrescriptionLoader`, `PrescriptionReprintService`), both directories.
  - `viewScript` and `ViewPreview2` only show a saved prescription, with GET and POST the first, with GET the second. What changes one has its own address and takes POST only:
    `viewScriptWithStamp` (after "Save And Print", signs with the stamp of the prescriber), `reprintPrescription`, `saveDigitalSignature` and `ViewAddRxComment`. The last three answer 204, before an empty 200.
  - `viewScript` with POST and without the number of a prescription saved the cards that were open and signed them. No page sends that: the prescribing page saves first and names the number. Now it only shows, and cards that are not saved get 409, as with GET before.
    The checks before a save (directions, dose range, written dispensing quantity) are those of the one save that is left, `writeScriptSaveAllDrugs`.
  - An unreadable number is 400; a number that the patient does not have, 0 and -1 included, is 404. The text `scriptId=null` is 400, before the same as no number.
  - Two reprints at the same moment are both recorded, and a signature or a reprint no longer writes back notes that were changed meanwhile: each of the three locks the row and changes its own column.
    A prescription that is gone when its reprint is to be recorded gives the failure page; before, the same.
  - The page after a reprint takes the number of prints from the first drug; before, only the last one of the reprint kept in the session was counted up, so the footer of a prescription with several drugs showed one print too few until it was loaded again.
  - `ViewAddRxComment` took the original notes or the version of the row instead of the digest, and answered the version in a header (`originalComment`, `originalVersion`, `X-Carlos-Rx-Comment-Version`). The page sends the digest and reads neither.
  Tests: `PrintedPrescriptionControllerUnitTest`, `SavedPrescriptionControllerUnitTest`, `SavedPrescriptionNotesUnitTest`, `PrintedPrescriptionLoaderUnitTest`, `SavedPrescriptionDaoTransactionIntegrationTest`, `RxPatientWriteAuthorizationUnitTest`, `RxAuditRowContentUnitTest`.

- rx-16 A course that ends after the year 9999 (`StagedSigNoticeFormatter`, `RxWriteScriptController`, `RxSubmittedCardsValidator`), both directories.
  - It has no end date that can be stored. Only a changed duration, unit or number of refills was refused; after a changed quantity, dose or frequency the prescription was stored without an end date. Now the card says so (`WriteScript.policy.noEndDate`, five languages), and the save answers 409 with that text.
  - A renewal without a change is asked as well: its directions are not checked again, but its end date is a new one. A favourite whose course has no end date keeps the question that it had.
  Tests: `RxWriteScriptControllerCardCorrectionUnitTest`.

- rx-17 Prescribing again (`RxRePrescribeController`), both directories.
  - Drugs that are ticked and renewed together now also ask "This drug was discontinued on … because of … Are you sure …", as each of them did when it was renewed alone; so does "renew all long-term drugs". `RxUtil.checkDiscontinuedBefore` was asked in the other two ways only.
  - The whole-page way (`rePrescribe2` without `method`, `method=represcribe2`) had no caller and is gone with its page functions. `prescribing` (the page as it was left) is an address of `PatientSelectionController`.
  Tests: `RxRePrescribeControllerUnitTest`, `PatientSelectionControllerUnitTest`.
- rx-18 Searching for a drug and choosing one (`RxSearchDrugController`, `addChosenDrug` of `RxStashController`), both directories. Pages, rights and the check of the patient are the same.
  - The list below the search box and the question whether a product is still sold have addresses of their own (`searchDrugSuggestions`, `searchDrugInactiveDate`), and both take POST only, as the pages send them. The page with the results refuses `method` (400).
  - `method=searchBrandName`, `searchGenericName` and `searchNaturalRemedy` had no caller and are gone.
  - A chosen drug that cannot be looked up says so on the prescribing page, as every other new card does. Before, the page came back without a word.
  Tests: `RxDrugSearchResponseUnitTest`, `RxChosenDrugUnitTest`, `RxInactiveDateUnitTest`, `RxPatientWriteAuthorizationUnitTest`.
- rx-19 The favourites of a prescriber (`RxAddFavoriteController`, `RxUseFavoriteController`, `RxEditFavoritesController`, `RxFavoriteService`), both directories.
  - After Delete the window stands at the list (`ViewEditFavorites2`), so opening it again repeats nothing. Before, it stood at the address that deletes.
  - Adding and changing answer 204, because the pages read no body. A refusal keeps its status and its header `X-Carlos-Rx-Review`.
  - A favourite of an imported drug that must be reconciled first is refused with 409 and `cds-reconciliation` when it is put on a card. Before, that was the failure page.
  - A number of a favourite that no favourite has is 404, also a negative one; that was 400 when it was put on a card.
  - The ways that returned a whole page (`updateFavorite`, `deleteFavorite2`, `addFavoriteStaticScript`, `addFavoriteWriteScript` with a page) had no caller and are gone.
  - Two windows that change one favourite are stored one after the other: the row is locked before it is read.
  Tests: `RxFavoriteWriteUnitTest`, `RxFavoriteFailureUnitTest`, `RxStashWriteIsolationUnitTest`, `RxEditFavoritesControllerUnitTest`, `RxFavoriteServiceIntegrationTest`.
- rx-20 Copying favourites from another prescriber (`CopyFavoritesController`, `RxFavoriteCopyService`), both directories.
  - Copy and "Save sharing preference" have an address each and lead back to the page, so that opening the window again copies nothing a second time.
  - The form sends the numbers of the ticked favourites (`favoriteIds`) instead of three fields for each row. A form that was open during the update gets "not found", and nothing is copied.
  - Copy without a tick or without a prescriber is 400 without the text that named the reason; the page of a failure never showed it. A failure gives the failure page, and nothing is copied. The page that said "saved, but the list could not be refreshed" is gone: the list is a request of its own now.
  Tests: `CopyFavoritesControllerUnitTest`, `RxFavoriteCopyIntegrationTest`.
- rx-21 The groups of favourites (`RxFavoriteGroupsController`) and the menus at the side (`RxSideMenuController`), both directories.
  - Every change of a group has an address of its own that takes POST only. Texts, statuses and the protection against a second click are the same. The page itself takes GET only and refuses `command` (400).
  - The six addresses of the menus stay as they are.
  Tests: `RxFavoriteGroupsControllerUnitTest`, `RxRequestedPatientAccessUnitTest`.
- rx-22 The text of a prescription in the encounter (`RxWriteToEncounterController`, `RxEncounterNoteResolver`, `RxEncounterNoteService`), both directories. Address, headers, statuses and the choice of the note are the same.
  - The note is stored and the draft that it contains is removed in one transaction. If the draft could not be removed, the note was stored nevertheless, and the chart offered the draft again.
  - A request without the text is 400. Before, the word "null" was added to the note; no page sends that.
  Tests: `RxWriteToEncounterControllerUnitTest`, `RxWriteToEncounterFacilityPolicyUnitTest`, `RxEncounterNoteServiceIntegrationTest`.
- rx-23 The lists of messages (`MessageListController`).
  - Archive, Mark as read, Mark as unread, Unarchive, Delete and Unlink lead back to the list, with its box, order and search. Before, the window stood at an address that takes POST only, and opening it again gave 405.
  - Delete of a message that was opened from the messages of a patient leads to the inbox if the request does not name the patient. Before, the list of a patient without a name came back, which was empty.
  - The list of a patient after a change is the same page as before the change, with the same check of the patient.
  Tests: `MessageListControllerUnitTest`.

## Nothing reaches it

- `PharmacyInfoDao.searchPharmacyByNameAddressCity`, `searchPharmacyByCity`, `getPharmacyByRecordID` and the two writes with single values: the pages filter the list in the browser. The five methods of the former
  `RxPharmacyData` that called them are gone.
- `RxDrugRef.getLastUpdateTime`.
- The second way to change and save one staged prescription in `RxWriteScriptController`, with its 37 form fields (`RxScriptForm`): the operation of the form had to be `update`, `updateAddAnother` or `updateAndPrint`,
  and a request with one of these words is answered before that code: `updateAndPrint` says whether the earlier save was stored, the others are refused with 409. What the user gets for an old form is unchanged.

## Addresses that go

| address | what it did | used by | instead | risk |
|---|---|---|---|---|
| `/rx/managePharmacy2`, `/carlosrx/managePharmacy2` | second name of `managePharmacy` | no page | `managePharmacy` and the addresses of its operations | none known |
| `/rx/addAllergy2`, `/rx/addReaction2`, `/rx/searchAllergy2` and the same below `/carlosrx/` | second names | the pages for allergies | the names without `2` | none known |
| `/rx/deleteAllergy`, `/rx/deleteAllergy2` and the same below `/carlosrx/` | changed the status, chosen by `action` | the lists of the allergies (`deleteAllergy2`) | `inactivateAllergy`, `reactivateAllergy` | a list left open during the update reports the change as refused until it is loaded again |
| `method=reorder` of `/rx/showAllergy`, `/carlosrx/allergies` | moved an allergy in the list | no page | nothing | none known |
| `/rx/updateDrugrefDB`, `/carlosrx/updateDrugrefDB` | all questions about the drug database | the administration page and every prescribing page | `startDrugrefUpdate`, `drugrefUpdateStatus`, `drugrefVersion` | a page left open during the update shows no version until it is loaded again |
| `/messenger/HandleMessages` | reply, reply to all, forward or delete, chosen by the button | the page of a message | `ReplyToSender`, `ReplyToAll`, `ForwardMessage`, `DeleteMessage` | a message left open during the update answers its buttons with "not found" until it is loaded again |
| `/messenger/ImportDemographic` | wrote a line to the log and showed a message | no page | nothing | none known |
| `/tickler/DbTicklerMain` | completed or deleted the ticked ticklers, chosen by the first letter of `submit_form` | the list of ticklers | `CompleteTicklers`, `DeleteTicklers` | a list left open during the update answers its buttons with "not found" until it is loaded again; no tickler is changed |
| `/tickler/DbTicklerDemoMain` | the same for the list of a patient | the list of ticklers of a patient | `CompletePatientTicklers`, `DeletePatientTicklers` | the same |
| `submit_form=Erase Completely` of both | did the same as Delete | no page | nothing | none known |
| `/cvc` | searched the vaccine catalogue, chosen by `method` | the page of the preventions and the window of a prevention | `/prevention/FindVaccines`, `/prevention/FindVaccineLots` | a page left open during the update finds no vaccines until it is loaded again |
| `method=view` of `/admin/phoneReview` | showed the lists, as without it | the menu of the administration | `/admin/phoneReview` | none, it is not read |
| `/rx/WriteScript`, `/carlosrx/WriteScript`, `/rx/UpdateScript`, `/carlosrx/UpdateScript`, `/rx/search`, `/carlosrx/search` | the operations of a card, chosen by `parameterValue` | the prescribing pages | an address for each operation (`moved-operations.tsv`) | a page left open during the update stages and saves nothing until it is loaded again: its requests get "not found" and the page says so |
| `/carlosrx/writeScript` | second spelling of the prescribing page | no page | `/carlosrx/prescribe` | none known |
| `/rx/deleteRx`, `/carlosrx/deleteRx` | deleted or discontinued a drug, or cleared the cards, chosen by `parameterValue` | the prescribing pages | `deleteDrug`, `discontinueDrug`, `clearStash` | a page left open during the update changes nothing until it is loaded again; Del says that the drug was not deleted, Discon that it was not discontinued |
| `/rx/deleteRx` and `/carlosrx/deleteRx` with `drugList`, and with `parameterValue=clearReRxDrugList` | deleted a list of drugs; emptied the list of renewals | a hidden form that no button sent, no page | `deleteDrug` for each drug; `writeScriptRemoveFromReRxList` | none known |
| `action=update` of `/rx/ViewUpdateForm`, `/carlosrx/ViewUpdateForm` | stored the form of a drug | the window itself | `updateDrugForm` | a window left open during the update stores nothing and shows "not allowed" (405) |
| `/rx/stash`, `/carlosrx/stash`, `/rx/rxStashDelete`, `/carlosrx/rxStashDelete` | took a card away, or chose the card of the retired editor | the prescribing pages (`rxStashDelete`), the retired editor (`stash`) | `deleteStashCard`, `/rx/editStashCard` | a page left open during the update keeps its card and says that it could not be removed |
| `/carlosrx/clearPending`, `action` of `/rx/clearPending` | the page `/rx/ViewScript2` closes its window; without `action=close`, the prescribing page | the form always sent `close` | `/rx/clearPending` | none known |
| `parameterValue=checkNoStashItem`, `setStashIndex` and `action=clearReRxDrugIdList` | counted the cards, chose a card, emptied the list of renewals | no page | nothing | none known |
| `saveAndPrint=true` of `/rx/viewScript`, `/carlosrx/viewScript` | signed with the stamp and showed the prescription | the prescribing pages | `viewScriptWithStamp` | "Save And Print" of a page left open during the update has saved the prescription, but the window says that the request was refused (400); it can be printed from the list of the patient |
| `/rx/rePrescribe`, `/carlosrx/rePrescribe` | reprinted a prescription (`drugList`), or staged the ticked drugs, with a form | no page | `reprintPrescription`, `rePrescribeSelected` | none known |
| `/rx/searchDrug`, `/carlosrx/searchDrug` with `method` | suggestions, the date since when a product is not sold, and three searches that no page used | the prescribing pages | `searchDrugSuggestions`, `searchDrugInactiveDate` | a page left open during the update finds no drugs until it is loaded again, and says so |
| `/rx/addFavorite2`, `/rx/addFavoriteWriteScript`, `/rx/addFavoriteStaticScript` and the same below `/carlosrx/` | made a favourite of a card or of a saved drug | the prescribing pages | `addFavorite` | a page left open during the update says that the favourite was not added |
| `/rx/updateFavorite`, `/rx/updateFavorite2`, `/rx/deleteFavorite2`, `/rx/useFavorite` and the same below `/carlosrx/` | changed, deleted or used a favourite | the list of favourites and the prescribing pages | `saveFavorite`, `deleteFavorite`, `stageFavorite` | a page left open during the update changes nothing until it is loaded again |
| `/rx/copyFavorite2`, `/carlosrx/copyFavorite2` | listed or copied favourites, or stored whether they are shared, chosen by `dispatch` | the page itself | `copyFavorite`, `copySelectedFavorites`, `saveFavoriteSharing` | a page left open during the update gets "not found"; nothing is copied |
| `command` of `/rx/favoriteGroups`, `/carlosrx/favoriteGroups` | the changes of the groups | the page itself | an address for each change (`moved-operations.tsv`) | a page left open during the update changes nothing and shows "not allowed" (405) |
