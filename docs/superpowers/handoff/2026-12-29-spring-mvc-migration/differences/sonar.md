# SONAR: faults that the analysis of the pull request named, and what was done

Form of `differences.md`; the numbers SONAR-n are placeholders for D numbers. "Before" is the Struts version; all these places were the same there.
Only what a user, an administrator or a later reader of the code can notice stands here. Repairs without any effect (a loop that ran once, a condition that was always true) are in the commits.

- SONAR-1 `encounter/displayContacts` (`EctDisplayContactsController`): the contacts panel of the chart, with `DEMOGRAPHIC_PATIENT_HEALTH_CARE_TEAM=false` (the default is `true`). The branch for a provider of the clinic
  asked for the contact type of an outside contact a second time and could never run. Before, a click on such a provider opened the record of the contact above it in the list, or did nothing when it was the first.
  Now an administrator gets the provider's record in Administration (`admin/ViewProviderUpdateProvider`, which checks its own right), everybody else reads "Cannot Edit", as the branch had been written.
  Tests: `EctDisplayPanelLinksUnitTest`. Recordings: only with that property and such a contact.
- SONAR-2 `admin/Flowsheet` (`FlowsheetController`), operations `getFlowsheet` and `list`: a flowsheet without a creator, or with one who is no longer known. Before, a flowsheet of either kind could not be opened in the
  editor (500), and a single one with an unknown creator made the whole list fail (500). `FlowSheetCustomController.createNewFlowSheet` stores no creator, so the first kind comes from normal use. Now the name is empty; the same
  for the provider a flowsheet belongs to. Tests: `FlowsheetControllerTest`. Recordings: 500 -> 200 for such rows.
- SONAR-3 `mcedt/upload?method=deleteUpload` (`UploadController`): a claim file that the server cannot delete. Before, the page came back without a word and the file was still in the list. Now the page names the files that could
  not be deleted; the other chosen files are deleted as before, and a file that is gone already stays without a message. Test: `UploadControllerOutboxReadUnitTest`.
- SONAR-4 REST `GET …/eforms/images` (`EFormsService`, `DisplayImageController.getFiles`): the image directory exists but cannot be read. Before 500 (null pointer), now an empty list and a warning in the log, like
  `EFormUtil.getFiles`, which had been repaired already. Test: `DisplayImageControllerUnitTest`.
- SONAR-5 `BillingInvoice?method=sendListEmail` (`BillingInvoiceController`): the branch asked for `sendEmail` a second time. Before, the request went on to "print one invoice": it returned the PDF of `invoiceNo` and wrote the "Printed"
  comment although nothing was to be printed. Now it is refused like `sendEmail` ("no longer supported", 500). No page sends it: the call in `billingONStatus.jsp` is commented out. Test: `BillingInvoiceControllerUnitTest`.
- SONAR-6 `demographic/DemographicExport` (`DemographicExportController`): `ReadMe.txt` and `ExportEvent.log` stayed open when writing them failed; now they are closed in every case. Test: `DemographicExportControllerTemporaryDirectoryUnitTest`.
- SONAR-7 Chart panels (`encounter/displayTickler`, `displayDocuments`, `displayEForms`, `displayEpisodes`, `displayMeasurements`, `displayContacts`): the name of the window an entry opens in is a number made from its text. One text in about
  four billion gave a negative number. Now all panels use `NavBarDisplayDAO.popupWindowHash`, as the forms panel already did; the number is the same for every other text. Test: `EctDisplayPanelLinksUnitTest`.
- SONAR-8 Session: the hits of the diagnosis search (`dxResearchCodeSearch`) go to the page as a value of the request and are no longer kept in the session until sign-out; the only reader is the page drawn next. `WLEditWaitingListNameAction`
  no longer reads the waiting list names for a session value that nobody read (one database query less). Tests: `DxResearchSiblingAuthorizationUnitTest`, `WLMutationControllersTest`.
- SONAR-9 Classes kept in the session that hold only definitions are `Serializable` now (`dxResearchCodingSystem`, `dxQuickListBean`, `dxQuickListBeanHandler`, `dxQuickListItemsHandler`, `EctStyleSheetBean`, `EctStyleSheetBeanHandler`,
  `ProviderNameBean`, `TypeListResult`, `TypeListData`, `CsnData`). Three values stay as they are, with a mark: the waiting list and the measurement types can hold data of patients, and the dates in the claims service's `Detail` are
  not serializable. Nothing writes sessions to disk: both `context.xml` files switch that off. Test: `SessionValueSerializationUnitTest`.

- SONAR-10 New immunization set (`encounter/immunization/config/initCreateImmunizationSet`, the messages for a missing name, for no rows and for no columns). In Polish a missing name of the set was reported as a missing surname, and "no
  columns" with the text about rows (the key stood twice, the second definition won); in French a missing name asked for the name of a "secure electronic transaction". Now each message names its field. English, Spanish and Portuguese were
  right. Test: `NewImmunizationSetJspIntegrationTest` (each failure alone, on the drawn page, in all five languages).
- SONAR-11 Antenatal psychosocial form (`form/formalpha.jsp`): two texts each served two places. The heading "How would you describe your relationship with your partner?" and the question about the parents' relationship shared one key; in
  French, Spanish and Polish the partner's place asked about the parents, and in English and Portuguese the parents' place asked about the partner. The same with "Prenatal education (refusal or quit)" and the check box for prenatal
  education services. Both have a key of their own now (`msgParentsRelationship`, `formPrenatalEducationServices`); the English wording is that of the printed form. The stored data and the field names are the same. Test: `AlphaFormQuestionsJspIntegrationTest`.
- SONAR-12 Texts with another meaning than the English ones, found while looking at the keys that stand twice: Portuguese prescription preview ("Pratique. Não.", which means "Practise. No.", for the licence number), observation date and encounter time in the chart, SIN in the
  patient record (it read "PECADO", a sin); Polish SIN (it read "NIP", the tax number), "next page". Table below.
- SONAR-13 French chart and search: the question before a note that is not saved said that OK goes on WITHOUT saving; OK saves the note. The message for a date of observation in the future said the date had been moved; the save is refused.
  The two print messages, the example of a problem status, the filter "all", the hint in the patient search (it asked for the social insurance number, not the health number). In French, Portuguese and Polish the button that goes one page BACK in
  the patient search read "Last page". Spanish: the button that signs off a lab result read "Recognized (plural)". Table below. Test for SONAR-10 to 13: `OscarResourcesBundleParseTest.shouldDefineKeyOnce_forRepairedTexts` (22 repaired keys must
  not get a second definition again; the same doubles still stand on `develop` and `release/2026.08`, so a merge can bring them back).

- SONAR-14 Ontario billing (`billings/ca/on/web/OntarioBillingFailures`, every address of `billings/ca/on`): a failure to load billing data that came inside another exception. The page said that the claim file could not be
  generated and that the batch had not been submitted, also after a report that only reads, and the log named the exception around it. Now the page and the log name the failure itself, with its phase. The Struts version did the same as the
  page now for a failure that came by itself; for one inside another exception it gave the general error page. Test: `BillingFileWriteErrorJspIntegrationTest`, `PageExceptionResolverUnitTest.shouldShowOwnPage_forExpectedFailureInsideOthers`.
- SONAR-15 Photo of a patient (`ClientImageController`, `POST /ClientImage`): a text field or a query parameter named `clientImageFileName` replaced the name of the uploaded file. A blank one ended with "Please select an
  image to upload.", another one decided the type the photo was stored under. Such fields have no effect now. An uploaded file that lies outside the directories for uploads (a wrong setting of the server; no request can cause it) is answered
  with 500 and "Error saving image." in every case; the 400 with "Invalid image upload." was only for a path that came with the request, which cannot happen. Test: `ClientImageUploadJspIntegrationTest`, `ClientImageControllerTest`.

### Table for the pull request: translations changed (docs/I18N-STANDARDS.md asks for the meaning in English)

| Language | Key | Text now | Meaning in English | Text before (what users saw) |
| --- | --- | --- | --- | --- |
| fr | `Error.setName.missing` | Vous devez entrer le nom du groupe d'immunisations | You must enter the name of the group of immunizations | Vous devez entrer un nom de transaction électronique sécurisée |
| pl | `Error.setName.missing` | Musisz podać nazwę zestawu szczepień | You must give the name of the set of vaccinations | Musisz podać nazwisko (surname) |
| pl | `Error.numCols.below.zero` | Wartość kolumny musi być większa niż 0 | The value of the column must be greater than 0 | wartość wiersza musi być większa niż 0 (row) |
| pl | `Error.numRows.below.zero` | Wartość wiersza musi być większa niż 0 | The value of the row must be greater than 0 | wartość wiersz musi być większa od 0 |
| fr | `encounter.formAlpha.msgRelationship` | Comment décririez-vous votre relation avec votre partenaire ? | How would you describe your relationship with your partner? | Comment était la relation entre vos parents? |
| es | `encounter.formAlpha.msgRelationship` | ¿Cómo describiría su relación con su pareja? | How would you describe your relationship with your partner? | ¿Como es la relacion entre sus padres? |
| pl | `encounter.formAlpha.msgRelationship` | Jak opisałaby Pani relację z partnerem? | How would you describe the relationship with your partner? | Jaki był stosunek twoich rodziców jak? |
| en | `encounter.formAlpha.msgParentsRelationship` (new) | What was your parents' relationship like? | | the question about the partner |
| fr | `encounter.formAlpha.msgParentsRelationship` (new) | Comment était la relation entre vos parents ? | What was the relationship between your parents like? | the same |
| es | `encounter.formAlpha.msgParentsRelationship` (new) | ¿Cómo era la relación entre sus padres? | What was the relationship between your parents like? | the same, without accents, in the present tense |
| pt_BR | `encounter.formAlpha.msgParentsRelationship` (new) | Como era o relacionamento entre seus pais? | What was the relationship between your parents like? | the question about the partner |
| pl | `encounter.formAlpha.msgParentsRelationship` (new) | Jak układały się relacje między Pani rodzicami? | How were the relations between your parents? | Jaki był stosunek twoich rodziców jak? |
| fr | `encounter.formAlpha.formPrenatalEducation` | Éducation prénatale (refus ou abandon) | Prenatal education (refusal or giving up) | Services d'éducation prénatale |
| es | `encounter.formAlpha.formPrenatalEducation` | Educación prenatal (rechazada o abandonada) | Prenatal education (refused or given up) | Servicios de educacion prenatal |
| pl | `encounter.formAlpha.formPrenatalEducation` | Edukacja prenatalna (odmowa lub rezygnacja) (CA) | Prenatal education (refusal or giving up) (CA) | przedporodowy usług edukacyjnych |
| en, fr, es, pt_BR, pl | `encounter.formAlpha.formPrenatalEducationServices` (new) | Prenatal education services; Services d'éducation prénatale; Servicios de educación prenatal; Serviços de educação pré-natal; Usługi edukacji prenatalnej | Prenatal education services | the text of `formPrenatalEducation` |
| fr | `encounter.unsavedNoteWarning.msg` | Votre note actuelle n'a pas été enregistrée. Cliquez sur OK pour l'enregistrer ou sur Annuler pour continuer à la modifier. | Your current note is not saved. Click OK to save it or Cancel to go on editing it. | Vous avez une note non enregistrée. Voulez-vous continuer sans enregistrer ? |
| fr | `encounter.pastObservationDateError.msg` | La date d'observation doit être dans le passé | The observation date must be in the past | La date d'observation est dans le passé. Elle a été reportée à l'heure actuelle |
| fr | `encounter.unsavedNote.msg` | Il y a une note non enregistrée pour ce client. Cliquez sur OK pour la modifier. | There is an unsaved note for this client. Click OK to edit it. | Note non enregistrée |
| fr | `encounter.printDate.msg` | Les dates de début et de fin doivent être précisées | The start and the end date must be given | Imprimer la date |
| fr | `encounter.printDateOrder.msg` | La date de début doit être antérieure à la date de fin | The start date must be before the end date | Imprimer dans l'ordre des dates |
| fr | `encounter.problemStatusExample.msg` | (actif/résolu/...) | (active/resolved/...) | Exemple de statut de problème |
| fr | `encounter.sortAll.title` | Tous | All | Trier tout |
| fr | `demographic.search.placeholder` (no page uses it) | Entrez le nom, le NAM, le no de dossier, etc. | Enter the name, the health number, the chart number, etc. | Saisir nom, NAS, no dossier, etc. (NAS: social insurance number) |
| fr | `demographic.demographicsearchresults.btnLastPage`, `demographic.demographicsearch2apptresults.btnPrevPage` | Page précédente | Previous page | Dernière page |
| pt_BR | the same two | Página anterior | Previous page | Última página |
| pl | the same two | Poprzednia strona | Previous page | Ostatnia strona |
| pl | `demographic.demographicsearch2apptresults.btnNextPage` | Następna strona | Next page | Next Page |
| es | `oscarMDS.segmentDisplay.btnAcknowledge` | Confirmar | Confirm (the page shows "Confirmado" as the status) | Reconocidos |
| pt_BR | `RxPreview.PractNo` | Licença | Licence | Pratique. Não. |
| pt_BR | `encounter.pastObservationDateError.msg` | A data de observação deve estar no passado | The observation date must be in the past | O tempo da consulta e o tempo de transporte devem ser especificados |
| pt_BR | `encounter.encounterTimeMandatory.msg` | O tempo da consulta e o tempo de transporte devem ser especificados | The time of the encounter and the travel time must be given | …devem ser apenas números digitais |
| pt_BR | `inboxmanager.document.changeView` (no page uses it) | Alterar visualização | Change the view | Documentos não atribuídos |
| pt_BR | `demographic.demographicaddrecordhtm.msgSIN`, `demographic.demographiceditdemographic.msgSIN` | SIN | SIN | PECADO |
| pl | the same two | SIN | SIN | NIP |

No native speaker has read these texts.

## Seen on the way, not changed

- `oscarReport/oscarMeasurements/InitializePatientsInAbnormalRangeCDMReport`: the line for all measuring instructions counts VALUES, the lines for one instruction count PATIENTS (only the first value entered at the same time). With two
  values of one patient at the same time the share can be above 100 %. The report on guidelines does the same only for blood pressure with one instruction. What was meant is not clear from the code.
- `admin/Flowsheet?method=getFlowsheet` for a flowsheet whose stored definition is missing answers without `items`; the editor page then stops at `xml.items.length`.
- `MsgDisplayMessagesBean.getOrderBy("")` fails for an empty (not missing) `orderBy`.
- Language files: 2,309 keys still stand more than once (en 5, fr 1,352, es 207, pt_BR 207, pl 538; `sonar-doubled-keys.txt` has them with all their texts in the order of the file, users see the last one). 818 of the 2,330 before had the same
  text twice; all 1,512 with different texts were compared with the English one, and the plainly wrong ones are repaired (SONAR-10 to 13). Left: a later ENGLISH text hides a translation at 17 French keys (`billing.*`) and 51 Spanish ones
  (`form.bcnewborn.*`; also `SearchDrug.msgProfileLegend` and `global.viewSpecsHistory`, which nothing uses), because the hidden translations are partly wrong themselves. Poor but understandable texts were left as well. A program could
  remove the definitions that never win and prove that the loaded texts are the same; that should wait until the trees that change all five files are merged.
- `oscarResources_pt_BR.properties`: about 85 keys that stand once carry the text of the key NEXT to them (`sonar-portuguese-neighbours.txt`, 99 pairs with the same text but different English ones; some pairs are harmless). Some mislead:
  `oscarMDS.segmentDisplay.formPatientName` reads "Data de nascimento" (date of birth), `encounter.noteBrowser.msgAcknowledgedOn` "Não reconhecido desde" (the opposite), `ConsultationFormRequest.btnImportSocHistory` "Histórico familiar"
  (family history), `share.CalendarPopUp.msgViewNextMonth` "Ver último mês" (last month), `billing.billingCorrection.msgServiceCode` "Data da visita" (date of the visit). That needs a translator who goes through the file.
- `billing.batchbilling.noServicecodeErr` in Spanish speaks of the diagnosis code, and its accents are broken.
- English "Last Page" on the button that goes one page back in the patient search was left: it can be read as "previous page", and `scripts/search-sort-patient-pages-playwright-checks.js` looks for it.
