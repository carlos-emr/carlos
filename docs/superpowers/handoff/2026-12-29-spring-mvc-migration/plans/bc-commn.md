# Module `bc-commn`: plan

Billing of British Columbia, and the pages of the package `commn` (contacts, pregnancy, episodes, clinic and sites, flowsheets, diagnosis report) with the pages of `clinical.gate` and `common.gate`.
The table `bc-commn-operations.tsv` has one row for every operation: old address, parameter that chose it, new address, HTTP method, right, firewall rule, callers, remark. The remark says what is in code already
("in code and tested", "in code (wip, tests not run)", "planned, a draft is there"). This page says how the operations are put together and what the table cannot say. What is finished, and in what state, is in the
two notes of the branches `bc-commn` (contacts and the other pages of `commn`) and `bc-2` (billing, invoices, referral doctors).

Short paths: `web/` = `commn/web/`, `bc/` = `billings/ca/bc/`, `gate/` = `clinical/gate/` (below the package root `io/github/carlos_emr/carlos`), `jsp/` = `src/main/webapp/WEB-INF/jsp/`, `js/` = `src/main/webapp/js/`,
`BC/` = `jsp/billing/CA/BC/`, `FS/` = `jsp/encounter/oscarMeasurements/adminFlowsheet/`. Line numbers were read before the conversion of 29 December 2026 and move: search for the name.
"Recorded" = a recording of the old version shows it. "Read" = from reading the source only: prove it with a test before the repair.

## 1. Rules that hold for every operation

1. An old address whose every value chose an operation disappears: 404. An old address with an operation of its own stays and answers 400 to the values that chose another operation (`params = "!method"`, or
   `params = {"method!=save", …}` where harmless values were sent). Values that only name the default, or that the code never knew, are ignored as before.
2. A plain save takes the old address only when the old name already says save, update or add and the request without the parameter only failed. Here: `ViewBillingDigUpdate`, `BillingDigNewUpdate`, `BillingCodeNewUpdate` (done).
3. Writes are `@PostMapping`, reads that only a link opens are `@GetMapping`, the rest `@GetOrPostMapping`. Each handler declares exactly the right that its branch checked. Rights do not change with the split.
4. One controller per feature, up to about 15 handlers or 600 lines; the one-page classes of the feature join it (section 3). Names in the words of the domain, no digits, no `…Page…`. A handler reads like a recipe; queries,
   rules and files belong to a service. No controller calls another one. No second object of the same request in a field.
5. A wrong result, a refusal without a word or a 500 for bad input is repaired when it lies in code that changes anyway and needs about 20 lines: test first, seen failing on the old code, a commit of its own, a line in the
   release notes. What is larger is listed only (notes, "Found, not changed").
6. A branch that nobody sends goes with its tests; a service method behind it that then has no caller stays and is listed. A function without a button stays and is listed. Every address that goes for good needs its reason
   (address, what it did, why it goes, where its work is done now): issue #7034 collects them. Written decisions of the release line stay valid.
7. A check that writes an audit row or refuses in its own form stays in the handler, which declares `@RequiresSignIn("why")`, and stands before the look at `problems.hasErrors()`.
8. Firewall rules name the new address exactly; addresses that are gone leave them (section 8).
9. Tests: `PageServletFixture` for address, right and refused input; the constructor and a direct call for the logic; `JspRenderServer` for what a page shows. No tests that only prove "wrong HTTP method". No new `PageRequests.answer/call`.
10. JSON through `JsonResponseWriter`, PDF through `ReportPdfResponse`. Numbers in a form record are `Integer`. Two writes that belong together stand in one service method with `@Transactional`.
11. Records after each portion: `src/test/resources/mvc/moved-operations.tsv` (one parameter per row, sorted), `page-routes.tsv` and `page-data.tsv`
    (`mvn test -Dtest='PageRouteTableUnitTest,PageDataUnitTest' -Dcarlos.updateRouteSnapshot=true` fails once by design), coverage floor files of classes that go, Sonar exclusions in `pom.xml`, `.github/spotbugs` entries,
    integrity values of scripts (`node scripts/sync-master-record-integrity.js --write`, `node scripts/chart-script-integrity.js --write`).

## 2. Decisions for this module

1. **Code lists beside a BC bill:** done. The button sends the whole code; Confirm has addresses of its own; one controller `BillingCodeSearchController` over `BcBillingCodeService`. It is the example for the others.
2. The link "edit Health Care Team" of the consultation (`jsp/encounter/oscarConsultationRequest/ConsultationFormRequest.jsp`, "contactList=HCT") opens the contact window of the patient; `method`, `contactList` and `view`, which
   nobody reads, go. It was probably meant to open `/demographic/ViewManageHealthCareTeam?view=detached` (finding, not changed).
3. What nobody opens goes, address by address (section 5). The four BC addresses that #6097 and #7207 keep (`saveAssocAction`, `ViewBillingTeleplanGroupReport`, `privateBilling/ViewStatement`, `privateBilling/PrintPreview`) stay
   as second addresses of the handler that does the work.
4. The 16 pregnancy methods of #7034 that nothing dispatches to move unchanged into a `PregnancyFormService` (request and response as arguments), with the comment of #4694. They are neither revived nor dropped.
5. Stored Teleplan reports, which clinics can download, link to `reprocessBill?billingmaster_no=…` and `billingTeleplanCorrectionWCB?billing_no=…`: both GET pages keep address and parameter.
6. Four repairs change what is stored (section 7): notes of a pregnancy, address and city of a site, a mistyped date in the BC code editor, the default billing form of a group. Each with its own test. The site was checked against
   #5067: keeping the stored address was not meant.
7. One search address for the five filters of the disease registry report. Seven addresses for the buttons of the adjust page and of Bill Status over one private save. Writes that stand in pages (`BC/settleBG.jsp`) move into handlers.
   An unknown contact or referral doctor answers 404, an unreadable number 400.
8. `/BillingInvoice` stays (the review record of #5332 asks for it) as the second address of the print handler, POST only; nobody posts to it.
9. `ViewAddMeasurementMap2` goes; the plain name `ViewAddMeasurementMap` shows its page (`addMeasurementMap2.jsp`, link "map"). The page that the plain name shows today is the one of `/encounter/oscarMeasurements/AddMeasurementMap`;
   `scripts/lab-excelleris-ontario-playwright-checks.js` has to open that address.
10. `/demographicSupport` gets `/demographic/CountryAndProvinceCodes`, `/demographic/PhoneAndAddressHistory`, `/demographic/CheckForDuplicates`. The name is not `AddressAnd…`: `HttpMethodGuardFilter` refuses every GET whose last part
    begins with add, delete, remove, save, submit, create, assign, complete, process, archive, merge, transfer, approve, reject, toggle, cancel, close or resubmit.
11. Controllers that publish themselves to the page (`ReceivePayment`, `ViewReceivePayment`, `BillingView`, `ViewBillingPreferences`) get view models.
12. Undeclared answer `Logout` (BillingAddCode, BillingEditCode, BillingReProcessBill, WcbForm, QuickBillingBC, QuickBillingBCSave): the branch without a signed-in user goes with the declared right. For BillingReProcessBill
    #5893 (C1-O1) asks for this and wants the callers confirmed and the validation written down.
13. Pages of BC carry one mark for the province (planned: `@OnlyInProvince` on the class, 404 elsewhere, before the right) instead of `BcBillingProvinceInterceptor` and the three checks by hand. Until it is there, new BC addresses
    outside `/billing/CA/BC/` must be added to the interceptor (`/quickBillingBCAddBill`, `/quickBillingBCRemoveBill`).
14. The older flowsheet editor (`FS/` ViewFlowsheetManager, FlowsheetAdd, AddTarget, AddWarning, Editor, ItemEditor) stays: on 25 December the maintainers wrote on #7034 that they likely need to keep or restore it.

## 3. Controllers

**`commn.web`**
- **Contacts** (`ContactController`, 11 operations): becomes three controllers over two services. The rules are out of the controller already (`PatientContactService`, `ContactDirectoryPersister`); the rest is a draft, see the notes.
  `PatientContactsController`: window with both lists, save of the lists, team member, remove. `PersonalContactController`: add, edit, view, save a person. `ProfessionalContactController`: search, add, edit, team member, save.
- **Pregnancy** (`switch`, unknown values 400): list, new, edit, create, complete. `authorizePatient` leaves the patient in a field that the redirect reads → return value. Token of `FormSubmissionGuard` as today. The static setting
  `labReqVersion` goes with the 16 methods into the service. `FrmBCAR2020LegacySaveUnitTest` calls `saveFormAjax()` itself.
- **Episode:** list, edit, save. A record with the fields of the page instead of the entity; the names lose `episode.`.
- **DemographicLookup** (Demographic with SearchDemographicAutoComplete): three JSON answers (decision 10). `getSubdivisionCodes`, an older copy of the province list, goes.
- **DxresearchReport:** page, search, download, add code, clear codes, description. The last three change something → POST. The session values `Counter` and `listview` are read by nobody.
- **ClinicManage:** page, update. **SitesManage:** list, new, edit, save; Cancel becomes a link. Both call `phones.refuse(checked, response)`: they change to `phones.requireValid()` as soon as `PhoneFormFailures` (draft of the contacts) is there.
- **SearchProviderAutoComplete:** `/provider/SearchProvider` stays for `js/carlosAutocomplete.js`; the lab search gets `/provider/SearchProviderForLab?term=`.
- **FlowSheetCustom** (POST only): six changes share `parseScopeContext`, `validateCustomizationPermissions`, `handleCascadeBlocked`, `resolveFlowsheet` and stay together. `createNewFlowSheet` shares nothing with them: a
  `FlowsheetCreateController` of its own, which takes `CREATE_FLOWSHEET_LOCK` with it (one static lock for all requests; it has an entry in `ControllerStateUnitTest`).
- **FlowSheetDrug:** `FlowSheetLinkDrug`, `FlowSheetLinkDiagnosis`. **GroupPreference:** page and save; choosing a form shows the page again. **ProviderNotification:** one operation, POST.
- **PageMonitoring:** done (`/PageMonitoringUpdate`, `/PageMonitoringCancel`).
- **BillingreferralEdit** with PrintReferralLabel: `ReferralDoctorsController`, or joined with the BC referral doctors; say in the commit which address edits which table. The paging form carries address and method
  (`ServerTablePage.publish`): the search publishes its own address.
- **BillingInvoice** is the base class of BillingInvoicePrint and BillingInvoiceListPrint: one controller with two POST handlers; `sendEmail` only throws and goes.

**`clinical.gate` and `common.gate` disappear.** Each page goes to the controller of its feature, in the package of the feature; the right stands on each handler where joined pages differ. Take a page along only if something reaches it.
- `ViewClinicalController` (112 addresses, 48 remain; `_eChart:r`, `ViewNewFlowsheet` asks `_admin` or `_admin.flowsheet` w; GET only): chart pages (`/casemgmt/` ViewCaseManagementEntry, ViewError, ViewForward,
  ViewGroupNoteSelectAction, ViewNoteBrowser, ViewUploadimage; `/encounter/` ViewAbout, ViewEcharthistoryprint, ViewEncounterPrint, ViewError, ViewFormlist, ViewHelp, ViewLicense): name still to find;
  `CalculatorController` (ViewCalculators and four below `calculators/`); consultations (3, and 11 below `config/`) into `encounter.oscarConsultationRequest.pageUtil`; `ImmunizationScheduleController` (ViewScheduleEdit,
  config/ViewCreateImmunizationSetInit); measurements (ViewAddMeasurementData, ViewCustomization, ViewExportMeasurement) and flowsheets (ViewTemplateFlowSheet, ViewTemplateFlowSheetPrint GET and POST, ViewHealthTracker, nine below
  `adminFlowsheet/`) into `encounter.oscarMeasurements.pageUtil`.
- `ViewMeasurementMapController` (6 addresses, 4 remain, `_admin` or `_admin.measurements` r) joins the measurements.
- The check of the named patient (parameters `demographic_no, demographicNo, demographicId, demographicID, demoNo`: 1 to 10 digits, above 0, else 400; two different ones are refused) becomes one shared collaborator of these controllers.
- `ViewOmdDiseaseList` and `ViewOntarioMDRedirect`: one `OntarioMdController` in the package of the feature that links to them. `OntarioMDRedirect` asks two general rights, one declared, the other in the handler.
- The chart module joins one-page classes of the same packages: agree on the controller before you write it.

**`billings.ca.bc`** (all others stay alone)
- `ServiceCode`: BillingAddCode, BillingEditCode, DeletePrivateCode, ViewBillingAddCode, ViewBillingAddPrivateCode, ViewBillingCodeAdjust, ViewBillingEditCode, ViewBillingPrivateCodeAdjust
- `ServiceCodeAssociation`: SaveAssoc, AssociateCodes, EditServiceCodeAssoc, DeleteServiceCodeAssoc, ShowServiceCodeAssocs, SupServiceCodeAssoc
- `ReferralDoctor`: AddReferralDoc, ViewBillingAddReferralDoc, ViewBillingManageReferralDoc
- `WcbForm`: ViewWCB, ViewWcbForms, ViewSupportIcd9, ViewSupportBodyPart, ViewSupportNatureInjury
- `TeleplanFile`: GenerateTeleplanFile, ViewBillingTeleplanGroupReport, SimulateTeleplanFile, DownloadBilling (in code, not tested)
- `Remittance`: ViewBillingTA, ViewReconcileReports, ViewGenTA, ViewGenTAS00, ViewGenTAS00ByOfficeNo, ViewGenTAS01, ViewGenTAS22
- `BillingReport`: ViewBillingReportCenter, ViewBillingReportControl, ViewBillingAccountReports, ViewBillingCalendarPopup, MSP/CreateBillingReport
- `ReceivePayment`: ViewReceivePayment. `BillingPreferences`: SaveBillingPreferences, ViewBillingPreferences
- `ThirdPartyAddress`: OnAddEdit3rdAddr, ViewOnSearch3rdBillAddr, over the same `BillingThirdPartyService` and view model assembler as the page of Ontario
- `BillingCorrection`: ViewBillingCorrection, ViewBillingCorrectionValid, ViewBillingCorrectionReview, BillingCorrectionSubmit. `BillingUnbill`: BillingDeleteNoAppt, BillingDeleteWithoutNo
- `quickbilling/QuickBilling`: QuickBillingBC, QuickBillingBCSave. `BcPrivateBillingStatement`: ViewPrivateBillingStatement, ViewPrivateBillingPrintPreview

What the operation classes share:
- **BillingReProcessBill:** the presence of `billCheck` or `billingmasterNo` chooses, then the text of the button chooses the status. One private save with the status as argument, eight handlers, 45 form values → one form class.
- **BillingSaveBilling:** three endings of one save under one guard scope (`BILLING_BC_SAVE`, stored results `saved`, `anotherBill`, `receipt:<ids>`).
- **WcbForm:** save and three endings; `/formwcb` stays the plain save, because rows of `encounterForm` and `carlos-forms` open `viewformwcb`, whose form posts there.
- **TeleplanCorrectionWcb:** Save and Settle Bill share the save, two checks and the status are the argument. **BillingEditCode:** only the JSON save survives; Back becomes a GET form.
- **Several general rights** (one declared, the other stays in the code): the pages of `BcBillingAdminPageAccess`, `SimulateTeleplanFile`, `supServiceCodeAssocSave/Delete`, `DxresearchReportEditDescription`.
- **Controllers that use each other** (→ classes outside): `BillingSaveBilling.rejectExpiredBillingSession`, `BillingBCSetup.handOver`, `BillingCreateBilling.patientsWcbForm`, `ViewBillingCorrectionValid.invoiceNumber`,
  `ViewReceivePayment.manualPaymentTypes`, `PrintReferralLabel.MAX_LABELS_PER_BATCH`, and `MAX_INVOICES_PER_LIST_PRINT`, which `BillingOnStatusViewModel` reads.
- **Targets of a forward keep the method:** `ProcessRemittance`, `/billing/CA/BC/billingSetup` (GET and POST), `/quickBillingBC`, `ViewGenRADesc`. `ViewGenTA` gets the file name from the servlet (property `TA_FORWARD`): address and POST stay.

Order: contacts → pregnancy, episodes, clinic, sites → demographicSupport, diagnosis report, flowsheets, group preference → clinical pages → for the billing part see the notes of `bc-2`.

## 4. Pages and scripts that build an address from parts

| where | what it does | what to do |
|---|---|---|
| `jsp/pregnancy/form.jsp:27,29` | hidden `method` beside the form address | address in the form tag |
| `js/demographic/province-lists.js`, `registration.js`, `record-details.js`; `jsp/demographic/demographiceditdemographic.js.jsp` | `/demographicSupport` and `method=…` on two lines, country unencoded | the three `/demographic/…` addresses, values as an object; no page loads the last file |
| `jsp/oscarReport/oscarReportDxReg.jsp:110-114,156,175,212,365` | radio button rewrites the form address; two buttons do it for good | form posts to `…Search`; `formaction` for download, add and clear |
| `jsp/admin/sitesAdminDetail.jsp:161,163`, `sitesAdmin.jsp:84,85,115` | hidden `save`; Cancel posts all fields as `view` | form address; links |
| `jsp/documentManager/showDocument.jsp:992,1004`; also `CreateLab.jsp`, `oscarMDS/Search.jsp`, `InboxhubForm.jsp` | `?method=labSearch` + `&term=` | the second address and `?term=` |
| `FS/EditFlowsheet.jsp:378-399,567,572,581,653` | `submitFlowsheetCustom({method: …})` builds a form with a relative address | the function gets the address as its first argument |
| `FS/EditFlowsheet.jsp:713`, `FS/NewFlowsheet.jsp:93`, `FS/UpdateFlowsheet.jsp:181` | address without directory (a search does not find the caller) | full addresses |
| `js/referral-label-checklist.js:115,119` | takes the address from the action of the search form | own `data-update-url` (`jsp/admin/billingreferralAdmin.jsp`) |
| `jsp/admin/groupPreferences.jsp:72,77,89` | script fills the hidden `method` | save gets `formaction` |
| `BC/billStatus.jsp`, `BC/adjustBill.jsp` | `submitOperation` by script; the text of the button is the operation | `formaction`; the first button stays the one that Enter presses |
| `BC/billingCreated.jsp`, `BC/formwcb.jsp`, `BC/billingTeleplanCorrectionWCB.jsp` | operation by name or text of the button | `formaction`, first button unchanged |
| `BC/billingEditCode.jsp:158,197` | `'billingEditCode?method=ajaxCodeUpdate'`, relative | full new address |
| `BC/quickBillingBC.jsp:202,257,258,262` | path + `?remove=` + row; form for `data` | the two new addresses, row as a field |
| `BC/settleBG.jsp:52-60,88` | the page writes and forwards to itself | handler of POST `SettleBG` |
| `BC/billingSVCTrayAssoc.jsp` | script fills the hidden `actionMode`; the paging form carries it | `formaction`, `form.action` for the delete link; publish an empty map |
| `BC/onAddEdit3rdAddr.jsp`, `BC/onSearch3rdBillAddr.jsp` | `submit` and `action=edit<name>` | as the page of Ontario |

Links in other modules' classes that belong to the operations here: `EctDisplayEpisodeController` and `EctDisplayPregnancyController` (change them with the addresses), `EctDisplayContactsController`, `HealthCareTeamBlockLoader`.
Browser checks that find the flowsheet form look for its id `FlowSheetCustomActionForm`: keep the id. Checks that read a script as text: `scripts/bc-eligibility-dialog.test.js`, `scripts/teleplan-send-once.test.js`,
`scripts/health-care-team-editor.test.js`, `scripts/contact-editor.test.js`, `scripts/carlos-csrf-form.test.js`.

## 5. Addresses and branches that go

Searched: pages, scripts, Java, tests, documents, `debian`, `release`, database scripts, dev container and the companion repositories. Installed eForms of a clinic could not be searched.
- **45 second doors of the clinical pages** (`/casemgmt/View…`, `/encounter/**/View…`; rows with "without its data"): the page belongs to a controller with an address of its own; opened by hand it is empty or answers 500.
- **10 parts of pages:** CaseManagementView, newCaseManagementView, newEncounterHeader, newNavigation, rightColumn, taglibs and the tabs allergies, prescriptions, reminders, ticklers of the older chart. The address goes, the file stays.
- **10 leftover pages, address and file go:** `casemgmt/` clientNeverInTheProgramError, footer, index, messages; `encounter/` billing, ViewAttachment, `oscarConsultationRequest/` nothingtoPrint and CalendarPopup,
  `oscarFacesheet/token_error`, `oscarMeasurements/newHistoryIndex`.
- **Aliases:** `ViewBillingSim`, `ViewGenSimulation` = `SimulateTeleplanFile` (gone in the unfinished commits of `bc-2`).
- **Branches nobody sends:** `ManageSites` `update`; `ManageBillingReferral` `searchByNo`, `searchBySpecialty`, `searchByName`; `billingEditCode` `submitButton=Edit`; `/BillingONReview` `getClinic`; two old button texts of `SaveBilling`;
  report kinds `billob`, `flu` (their buttons stand in HTML comments; `scripts/billing-bc-unbill-stored-status-playwright-checks.js` then posts to `BillingDeleteNoAppt` itself).
- **Nothing reaches it, stays with right and method, listed for #7034:** `/BillingInvoice`, `/BillingONReview` (#5332), `/notification/create`, `BillingDeleteNoAppt` (after `billob` and `flu` are gone), `DxresearchReportEditDescription`
  (#5344), `/encounter/ViewEncounterPrint` (#5599), the bill correction of BC (`ViewBillingCorrection`, `…Valid`, `…Review`, `BillingCorrectionSubmit`), the older flowsheet editor (decision 14).
- **The 16 pregnancy methods** (decision 4): `getLatestFormIdByPregnancy`, `createGBSLabReq`, `createMCVLabReq`, `getAllergies`, `getMeds`, `saveFormAjax`, `getMeasurementsAjax`, `saveMeasurementAjax`, `getAR1Labs`, `loadEformByName`,
  `createGCTLabReq`, `createGTTLabReq`, `getEformsByGroupAjax`, `getEformsByGroup(String)`, `recordPrint`, `getPrintData`. `PregnancyControllerUnitTest` and `scripts/pregnancy-lifecycle-playwright-checks.js` prove the 400.

## 6. Forms

- Entities bound with nested names become records with plain names: contacts (draft), episode, site (`site.…`), clinic (`clinic.…`). The record has exactly the fields of the page, and the copy to the entity names them: a field that the page
  does not send keeps its stored value. The names also stand in `PhoneColumnForm`, `PhoneFields`, `data-carlos-phone-ext`, the firewall and the browser checks. `associateCodesAction` keeps `svcAssoc.serviceCode`, `svcAssoc.dxCodes`.
- Many values: TeleplanCorrectionWcb 63, WcbForm 57, ViewWCB 57 (only `demographic_no`, `provNo`, `formId` are read), BillingReProcessBill 45, BillingCreateBilling 41, SaveAssoc 40 (five are read), preferences and BillingUpdateBilling 13,
  CreateBillingReport and BillingView 12, AddReferralDoc 11, payments 8, QuickBillingBCSave 7, QuickBillingBC 6. The setters `w_…` of WcbForm and TeleplanCorrectionWcb strip line breaks: keep that.
- State of one request in fields, more than form values: Pregnancy (`demographicNo`), FlowSheetCustom (`createdFlowSheetId`), BillingCreateBilling (four rule helpers that keep the last patient, code or count), BillingReProcessBill (`MSPReconcile`).

## 7. Defects to repair with the code (each with a test, and a line in the release notes)

**Stores something wrong**
- `EpisodeController`: every save writes `notes = null`, because the form has no such field. The notes of a pregnancy (`jsp/pregnancy/form.jsp:46`) stand in the same row and are lost when somebody saves it as an episode.
- `SitesManageController:158-159`: the stored address and city replace the ones that were typed. A test pins it; it was not meant (decision 6).
- `BillingEditCodeController:91-92`: an unreadable start or end date becomes null and erases the stored one. Right: 400, like the price.
- `GroupPreferenceController:110,122`: only an empty group name clears the default form, and no box has one, so a default can be changed but never taken away. "Saved" also stands there when nothing was chosen.

**500 today, right is 400 or 404**
- *Recorded:* Episode with an unreadable id; `/demographicSupport` with an unknown country; FlowSheetCustom without a form value; `ViewUpdateFlowsheet` without parameters; SearchProvider without a term; the disease registry report without a
  readable provider, `editDesc` with an unknown code; `/notification/create` with a text that is too long; `BillingInvoicePrint` and the list print with an unreadable number, the list print without a choice; without their parameters
  `ViewCaseManagementEntry`, `ViewAddMeasurementData`, `immunization/ViewScheduleEdit`, `ViewDisplayDemographicConsultationRequests`.
- *Recorded, British Columbia:* `billingEditCode` with an unknown code; `AddReferralDoc` without a readable number; `SaveBillingPreferences`; `quickBillingBC` with an unreadable line; `ViewGenTAS00`, `S01`, `S22` without `rano`;
  `ViewWcbForms`; `BillingCorrectionSubmit` for a bill without a provider (a message instead); `viewReceivePaymentAction?paymentReceived=true` (goes with the view model).
- *Read:* `/demographicSupport` with an unreadable patient; FlowSheetCustom without a measurement or with an unreadable number; the PDF of `createBillingReportAction` without a readable `rano`; `AddReferralDoc` says "saved" for an unknown
  number; the WCB correction with values that are longer than their columns.

**Refusal without a word, or the wrong word**
- ClinicManage answers 404 and 409 with an empty page, hide and update of a flowsheet entry 404. After a refused code or price everything typed is lost (`BillingAddCode`, `supServiceCodeAssocAction`).

**Wrong result**
- After "Download Excel" the disease registry report keeps the address of the download: the next Search downloads again.
- The health tracker is left after hide, restore and update, because only the other actions pass `htracker` on (`FS/EditFlowsheet.jsp:567,572`, `FS/UpdateFlowsheet.jsp:181-192`), against `docs/health-tracker.md:223-230`.
- `ViewSettleBG?settled=true` opened by hand says "completed" although nothing was settled.

**Leftovers to remove on the way:** `CreateBillingReportController` (three unused methods); script functions that nothing calls in `BC/billingView.jsp` and `BC/billingCreated.jsp`; the branch `GOBACKWCB` (`billingCreated.jsp`);
`BillingSaveBilling.billingIds`; `tracker=slim` (`FS/EditFlowsheet.jsp`); `dboperation`/`hotclick` in the four report parts; `reloadPage` in `addMeasurementMap2.jsp`.

## 8. Firewall

File `debian/assets/modsecurity/REQUEST-900-EXCLUSION-RULES-BEFORE-CRS.conf`. The same lists stand in `ClinicalProseWafExclusionRegressionTest`, `CredentialFormWafExclusionRegressionTest` and `scripts/waf/check-clinical-policy.py`.
The lines were proven with the real engine; the names of the contacts there were the old field names, so prove them again with the plain ones.

| rule | today | afterwards |
|---|---|---|
| 1099, all prose routes | `Pregnancy`, `demographic/Contact`, `Episode`, `admin/ManageClinic`, `reprocessBill`, `formwcb`, `billingTeleplanCorrectionWCB` | `PregnancyCreate`, `PregnancyComplete`, `demographic/ContactSaveList`, `demographic/ContactSave`, `demographic/ContactSaveProfessional`, `EpisodeSave`, `admin/ManageClinicUpdate`; the saves of the adjust page, `formwcb` with its two endings, the two saves of the WCB correction |
| 1098 `notes` | `/Pregnancy` with `method=create` or `complete` | `^/carlos/(?:PregnancyCreate\|PregnancyComplete)(?:[;?]\|$)` and `REQUEST_METHOD` POST; the conditions on `method` go |
| 1162 | `demographic/Contact`, `contact.note`, `pcontact.note` | `^/carlos/demographic/(?:ContactSave\|ContactSaveProfessional)(?:[;?]\|$)`, field `note` |
| 1167 | `Episode`, `episode.description` | `EpisodeSave`, plain name |
| 1173 | `admin/ManageClinic`, `clinic.…` | `admin/ManageClinicUpdate`, plain names |
| 1137 `notes`, `messageNotes` | `reprocessBill` | `reprocessBillSave`, `…Resubmit`, `…ResubmitAndClose`, `…Settle`, `…RevertToPaidWithExplanation` |
| 1164, 1165 `w_…` | `formwcb`, `billingTeleplanCorrectionWCB` | plus `formwcbSaveAndClose`, `formwcbSaveAndBill`; `billingTeleplanCorrectionWCBSave`, `…Settle` |
| 1337 passwords | `ManageTeleplan` | three addresses (in the unfinished commits of `bc-2`) |
| notes of a row (`RESPONSE-999-EXCLUSION-RULES-AFTER-CRS.conf`) | `contact_<n>.note` on every address | unchanged; its comment names `/demographic/Contact` |

The new address of the team panel, `demographic/ContactSaveTeamMember`, sends no text and needs no rule.
