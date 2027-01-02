# Billing of British Columbia, invoices, referral doctors

Read the plan of the module `bc-commn` and its table of operations first. Here stands only what is done, and what the two
do not say. My part of the table: `/billing/CA/BC/*` (without the search of codes beside a bill, which is finished),
`/quickBillingBC`, `/BillingInvoice*`, `/BillingONReview`, `/admin/ManageBillingReferral`.

## State

One patch, `bc-2.patch`, made on the state of the last push. It holds one portion, the Teleplan page, and the tables of
addresses are written for it. **It is not finished:** the code
is complete and compiles, but one of its test classes and all tests of the lists have never run on it.

What it does:

- `ManageTeleplanController`: the page (GET, refuses the parameter `method`) and eleven operations
  (`ManageTeleplanSetUserNameAndPassword`, `…SetPassword`, `…ChangePassword`, `…FetchSequenceNumber`, `…SetSequenceNumber`,
  `…FetchBillingCodes`, `…CommitBillingCodes`, `…UpdateDiagnosticCodes`, `…UpdateExplanatoryCodes`, `…FetchRemittance`, `…CheckEligibility`).
- `TeleplanSendController` (`…SendFile`), `TeleplanFileController` (create, simulate, download, and the bookmark
  `ViewBillingTeleplanGroupReport`), `TeleplanMessages`, `TeleplanDiagnosticCodeParser`.
- The three controllers carry `@OnlyInProvince(OnlyInProvince.Province.BRITISH_COLUMBIA)`; no class of the base has the mark yet.
- Gone: `SimulateTeleplanFileController`, `DownloadBillingController`, `GenerateTeleplanFileController`,
  `ViewBillingTeleplanGroupReportController`, the addresses `ViewBillingSim` and `ViewGenSimulation` (second names of
  `SimulateTeleplanFile` that nothing opens).
- Firewall rule 1337 names the three addresses with a password; `CredentialFormWafExclusionRegressionTest` and
  `scripts/waf/check-clinical-policy.py` follow. The Sonar exclusions in `pom.xml` name the new files.
- The browser check of the eligibility dialog holds back every address that asks Teleplan (`TELEPLAN_ADDRESSES`), and a
  Node test compares that pattern with the route table.
- Six repairs, with texts in five languages: an unreadable line of the fee list is refused before the first code is stored;
  Teleplan's closing line and lines without a code or a text are no diagnostic codes; an unknown patient is 404 and Teleplan
  is not asked; the page says how many codes it added or changed and that none was chosen; it says that the data centre
  number is missing; the fee list writes Teleplan's texts as text.

Results on the state of the patch:

- One run of nine classes: 213 tests passed, 6 failed. The classes: `ManageTeleplanControllerUnitTest`,
  `TeleplanSendControllerUnitTest`, `TeleplanSubmissionJspIntegrationTest`, `ManageTeleplanJspIntegrationTest`,
  `ManageBillingCodesJspIntegrationTest`, `BcTeleplanAccessValidatorUnitTest`, `ViewShareCalendarPopupControllerTest`,
  `CredentialFormWafExclusionRegressionTest`, `SonarPathTraversalExclusionPolicyUnitTest`.
- The six failures were mistakes in three tests: `shouldAddNewCodesAndChangeThePriceOfKnownOnes_whenTheUserHasChosenThem`,
  `shouldPassOnTheUpload_thatASendAgainNames` (four cases) and
  `shouldSendBackAndShowTheWholeLine_forTextWithSignsOfMarkup`. They are corrected and compile, **but did not run again.**
- **Never run:** `TeleplanFileControllerUnitTest`, `BcBillingProvinceInterceptorUnitTest`, `BcCompatibilityRoutesUnitTest`,
  `BcBillingAdminPageLinksRegressionTest`, `BcBillingPageLinksRegressionTest`, `AdministrationBillingMenuIntegrationTest`, and the
  tests of the lists (`MovedOperationsUnitTest`, `PageControllerWiringUnitTest`, `PageControllerConstructionUnitTest`,
  `PageRoutesUnitTest`, `DeclaredRightsUnitTest`, `MutatorActionGetRejectionContractUnitTest`, `HttpMethodGuardFilterUnitTest`,
  `JspOutputEncodingPolicyUnitTest`, `PageControllerUsersUnitTest`). Run these first.
- `PageRouteTableUnitTest` and `PageDataUnitTest` ran only to write their tables, not to compare them. The line of
  `teleplan/ManageBillingCodes.jsp` in `jsp-raw-scriptlet-baseline.txt` (10 → 5) was counted by hand with the rule of its test.
- Checkstyle: clean. The firewall rules were compared with the real engine: 17 operations of the module, 82 requests, none
  treated differently.
- Node: `bc-eligibility-dialog`, `teleplan-send-once`, `mutator-get-rejection-live`: 43 of 43.
- **Never run either:** `TeleplanExportMariaDbIntegrationTest` (needs MariaDB; one of its tests was rewritten for the new
  controller), SpotBugs, the browser checks, the page build with `jspc`, the comparison of old and new answers.

## Not finished

- **The six repairs were not seen failing without their code.** Their tests are `shouldStoreNothing_whenOneOfTheLinesCannotBeRead`,
  `shouldSayThatNothingWasChanged_whenNoBillingCodeIsChosen`, `shouldAddOnlyUnknownDiagnosticCodes_whenTeleplanSendsItsList`,
  `shouldNotAskTeleplan_whenThePatientIsUnknown`, `shouldSayWhatIsMissing_whenTheDataCentreNumberHasNotFiveCharacters` and the
  class `ManageBillingCodesJspIntegrationTest`.
- `.github/spotbugs/spotbugs-exclude.xml` keeps four entries for methods of `ManageTeleplanController` that are gone
  (`updateteleplanICDCodesList`, `updateExplanatoryCodesList`, `checkElig`, `sendFile`). Files are opened in one private
  method, `open`, which has its own `@SuppressFBWarnings`.
- Release notes: `ManageTeleplan?method=…` is answered with 400 (GET) or 405 (POST); the pages for creating, simulating and
  downloading a claim file take no other method than their forms and links use; an unreadable patient number is 400; the
  simulation ignores `curDate`, which no page of British Columbia sends.

## Next steps

Everything else of my part has its old form (`@PageController`, `extends PageSupport`, one handler `execute`). Order:
adjust page and Bill Status → bill → WCB → service codes and their associations → referral doctors → invoices → quick
billing, settle, third-party addresses → remittance and reports → payments, preferences, correction, small pages.

- **Adjust page (`reprocessBill`, `BillingReProcessBillController`, 907 lines).** The GET page keeps `billingmaster_no`, and
  `billingTeleplanCorrectionWCB` keeps `billing_no`: stored Teleplan reports that clinics download link to both. The first
  button of `adjustBill.jsp` stays the one that Enter presses. `createBillingReProcessBillForm` is an unused copy.
- **Bill (`BillingSaveBillingController`, 970 lines).** One private save, three handlers, one guard scope
  (`BILLING_BC_SAVE`) with its stored results `saved`, `anotherBill`, `receipt:<ids>`. Write the test of a repeated
  submission first. The two old button texts are dead.
- **Controllers that call each other** and what has to leave them: `BillingSaveBilling.rejectExpiredBillingSession`,
  `ViewReceivePayment.manualPaymentTypes`, `ViewBillingCorrectionValid.invoiceNumber`, `BillingCreateBilling.patientsWcbForm`,
  `BillingBCSetup.handOver`. The invoice classes are each other's base class: their shared part becomes a collaborator.
- **WCB.** `formwcb` stays as the plain save (rows of `encounterForm` open it). The setters `w_…` strip line breaks: keep
  that. The correction page checks four fields but not the employer's name (25), area (3), phone (7), address (25), city
  (25) and WCB number (25), so a longer value ends in an error: `maxlength` and the same check in the handler.
- **Save of associations:** `associateCodesAction` keeps the names `svcAssoc.serviceCode` and `svcAssoc.dxCodes`. Tests make
  `BillingAssociationPersistence` with `mockConstruction`; five of them change when it is injected.
- **Settle.** `ViewSettleBG` writes from the JSP: it calls `MSPReconcile.settleBGBillsWithReport()` when `settled=false` and
  forwards to itself. The write moves into the handler of POST `SettleBG`; `settled=true` in the address claims a success
  that never happened.
- **Edit of a service code:** an unreadable start or end date erases the stored one (→ 400).
- **Third-party addresses:** same names, methods and rights as `ThirdPartyAddressController` of Ontario, over the same
  `BillingThirdPartyService` and `OnThirdPartyAddressEditViewModelAssembler`.
- **Province.** Put `@OnlyInProvince` on each class that you divide, write the test that every controller below
  `billings.ca.bc` has it, and take out `BcBillingProvinceInterceptor` with the last one. Until then it compares whole
  addresses: `/quickBillingBCAddBill` and `/quickBillingBCRemoveBill` have to be added there, in
  `scripts/mutator-get-rejection-live.test.js`, `scripts/mutator-get-rejection-live-playwright-checks.js`,
  `scripts/billing-bc-province-guard-playwright-checks.js` and in its test. Three controllers ask for the province themselves
  (`ViewPrivateBillingStatement`, `BillingReProcessBill`, `ViewWcbForms`); `BcBillingProvinceGuardUnitTest` calls their
  `execute` and has to ask the servlet instead.
- **Firewall**, proven with the real engine but not yet written: 1137 names the five saves of the adjust page
  (`reprocessBillSave`, `…Resubmit`, `…ResubmitAndClose`, `…Settle`, `…RevertToPaidWithExplanation`); 1164 `formwcb`,
  `formwcbSaveAndClose`, `formwcbSaveAndBill`; 1165 `billingTeleplanCorrectionWCBSave`, `…Settle`; 1099 all of these except `formwcb`,
  which stays, and no longer `reprocessBill` and `billingTeleplanCorrectionWCB`.
- **Traps.** `HttpMethodGuardFilter` refuses GET on names that begin with add, save, delete, remove, submit, cancel, close …
  `saveAssocAction`, `ViewBillingTeleplanGroupReport`, `privateBilling/ViewStatement` and `privateBilling/PrintPreview` stay
  although nothing in the program opens them (promised in the release documents). `ViewGenTA` keeps address and POST: a
  setting names it as the target of a forward. Teleplan is an outside system: the tests put a mock in the place of
  `TeleplanAPI` (`mockConstruction` with `delegatesTo`), and no check may send to it.
- `ClinicSettings` (test support) sets values of `CarlosProperties` for one test and puts the old ones back.

## Found, not changed

Read in the source, not run.

- `TeleplanDiagnosticCodeParser`: the code has five columns, its text begins in the fifth: wrong for a code of five
  characters, if Teleplan sends such codes. Needs the description of the file.
- `BillingCodeData.updateBillingCodePrice` looks for a price that is valid today, the check before it for any price: a
  code whose only price begins in the future ends in an error.
- `GenTaController`: an empty line in a remittance file ends the import with an error.
- `billingView.jsp` and `billingCreated.jsp` hold script functions that nothing calls (`ScriptAttach`, `OtherScriptAttach`).
