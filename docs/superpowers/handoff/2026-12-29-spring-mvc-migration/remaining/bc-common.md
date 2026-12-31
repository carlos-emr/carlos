<!--
SPDX-FileCopyrightText: 2026 CARLOS Contributors
SPDX-License-Identifier: CC-BY-4.0
-->
# BC billing, contacts, clinic, flowsheets, ticklers: state of the move to Spring MVC

Final head: `3291d0b86bc604c775aad32ee5a17c54c34af3f3`. The patch `bc-common-account-reports.patch` applies to it.

## Converted
- BC billing: fee schedule and MSP fees, code associations, referral doctors and labels, preferences, private statements, receive payment, Teleplan account, files and remittances, settling, correction and unbilling, view and receipt of a bill, invoice PDF.
- Contacts and health care team, contact directory, patient search and lookups, pregnancies and episodes, clinic and sites, group preferences, disease registry reports, flowsheet settings, windows of the chart that only show a page, ticklers (windows, list, creation).
- Changed behaviour: rows `Dnew-bc-commn-1` to `-76` in `docs/spring-mvc-migration.md` (16, 18, 31, 34 are gaps). Old and new addresses: `src/test/resources/mvc/moved-operations.tsv`.

## Tests
- Up to 7f75c4971d3 every test class of the line was green once (not all on the same commit). Reviewed by three readers up to there; their Critical and Important findings are repaired in e432dec136b (flowsheet targets) and 3b99825de53 (fees), the smaller ones mostly in a9155b38813.
- Final head: compiled. 21 classes for fees, flowsheet editor, settling and ticklers and the lists of addresses: 583 tests, 10 red in two classes; after the repair of these two (`BcBillAmountUnitTest`, `AddTicklerControllerUnitTest`) both are green. `BcBillAmountUnitTest` follows a fee into the stored bill.
- **Changed after their last green run and not run again:** `ClinicInformationService`, `ClinicManageController`, `PatientContactsController`, `ReferralLabelController`, `DemographicLookupController`, `SearchDemographicPatientLock`, `PregnancyFormService`, `FrmBCAR2020LegacySave`, `BillFormWindowController`, `CredentialFormWafExclusion`, `ConsultationAttachmentsNotIncludedNotice` and `MSPReconcileHistory` tests; the page test for the price in `billingBC.jsp`; `TicklerNoteService` tests. The declarations of all handlers were checked on the final head: no finding.
- A further reader read the later commits on 31 December, up to `a785a569a49`: one small finding, open. On the BC bill form with the private form as the clinic's default, "Go Back" shows MSP prices beside "Private" (`billingBC.jsp:320`). The new tests were not shown to fail without the repair.
- Not run: browser, MariaDB (`TeleplanExportMariaDb`, `BcBillingNativeMariaDb`, `BillingUpdateBilling…`, `CdsExportNoteLinkMariaDb`), the real firewall engine, compiling all JSPs.
- The price reload in `billingBC.jsp` (`loadServiceCodes`, when the day or the kind of bill changes) has no test: check it in a browser first, together with `billing-bc-two-window-isolation`, which counts reloads of the form.

## Open, most important first
1. **Bill flow, still in the old form:** `BillingBCSetup`, `BillingCreateBilling`, `BillingSaveBilling`, `BillingReProcessBill`, `TeleplanCorrectionWcb`, `ViewWCB`, `WcbForm`, `QuickBillingBC`, `QuickBillingBCSave`. Plan and new addresses: `plans/bc-commn.md` and `tables/bc-commn-operations.tsv` of the handoff folder. Keep: the lock on the claim before it is compared, `correctionVersion`, all rules for health numbers, one transaction for a save, the opening of Adjust Bill as a read-only service method.
2. **Accounting reports** (the patch; written with tests, never compiled). Also adapt `BcBillingNativeMariaDbIntegrationTest.accountingPdf`, `HttpMethodGuardFilterUnitTest`, `controllers-used-by-controllers.txt`. Register rows: PDF without a readable `rano` 400 (was 500), CSV for a provider without a practitioner number 400 (was 500).
3. **Messenger**, 10 classes (`ViewAttachmentFrameset`, `MsgPreviewPDF`, `MsgAdjustAttachments`, `ViewCreateMessage`, `SendDemoMessage`, `ClearMessage`, `DemographicLinkMsg`, `CreateMessage`, `MsgWriteToEncounter`, `Transfer/*`): after the prescriptions line is joined; it has `MessageAttachmentController` and `MsgSessionBeanResolver`, which they need. Four tickler controllers (`EditTickler`, `EditTicklerTextSuggest`, `DbTicklerDemoMain`, `DbTicklerMain`) are converted there.
4. **Tests that a reader missed and that are still missing:** the rollback of a refused remittance file without MariaDB (`TeleplanRemittanceImportService`; five refusals and a missing file); "a settled claim stays settled when a later refusal comes" (`MSPReconcileHistoryUnitTest`, lost both assertions on `SETTLED`).
5. **Register rows not written:** requests without a needed parameter 400 (`ViewCaseManagementEntry`, `ViewScheduleEdit` `node`, `ViewAddMeasurementData`, `ViewUpdateFlowsheet`, consultation list `de`, `deleteServiceCodeAssoc` without `svcCode`, `StatementPreview`); one common row for `/billing/CA/...` addresses that lost a method; `250D` (number and one letter) is now looked up as a whole code.
6. **Common parts** not merged into this line before it was landed: writes, tracing, validation. Afterwards: checks from handlers to the forms (`PrivatePaymentController.problemOf`), one empty value for pages that replace a stored list (associations, contact lists, group forms), writes in `BillingReProcessBill`, `BillingSaveBilling`, `WcbForm`, `TeleplanCorrectionWcb`, `TeleplanAPI.readReply`.
7. **Helper classes that fetch their own services:** `MSPReconcile` (29), `BillingFormData` (22), `ServiceCodeValidationLogic` (10), `MsgDisplayMessagesBean` (10), `BillingHistoryDAO`, `GstReport`, `MsgMessengerGroupData`, `MsgAttachmentAccess` and smaller ones. Servlet: the Teleplan branch of `/servlet/OscarDownload`; no page leads there, `/billing/CA/BC/DownloadBilling` replaces it.
8. **Lists outside this line:** coverage floors of deleted classes (`scripts/coverage/floors/**`: BC billing, contacts, clinic, tickler, `TicklerData`, `dbBillingData`, `ViewBillingGetPriceCode`); in `docs/testing/release-2026.08-ci-browser-fixtures.json` the hash of `scripts/phone-input-browser-check.js` is `cfccbbf2797667ae48a9d981b5b2c6fdf3b994f72898b819b5f6d0f3a7a98dbe`; names of renamed tests in `release-2026.08-verification.json`. `.github/spotbugs/spotbugs-exclude.xml` 232-254 and 987-1005 name classes that are gone (a change for the owner).
9. **Small defects known and left:** a five-character Teleplan diagnosis code repeats its last character in its text (`TeleplanDiagnosticCodeParser`, needs a real sample); opening a consultation adds the specialist to the care team (`ConsultationFormRequest.jsp:405-417`); choosing another code in the fee window of Adjust Bill keeps the GST flag of the old one; two simultaneous first saves of billing preferences or associations can store rows twice; the "limit results" box of the referral list does nothing.

## Browser checks to run
All `billing-bc-*`, `authz-bc-billing`, `authz-read-*`, `get-reject-*`; `flowsheet-*`, `health-tracker`, `diagnosis-flowsheet`; `contact-editor`, `contact-shared-directory`, `phone-numbers`; `admin-manage-sites`, `clinic-address-admin`, `clinic-demo-name`; `referral-labels`, `consultation-*`, `measurement-*`, `echart-*`, `patient-photo-upload`, `pregnancy-lifecycle`, `episode-coding`; `appointment-patient-typeahead`, `schedule-quick-search-appointment`; all `*tickler*`.

## Decisions of the owner
- Shall the older bill correction of BC go away (#4695)? Proposal: yes.
- Filed for the release: #7952, a bill can be stored with the wrong fee.

## Traps
- The order of flowsheet lines decides a colour. Never read targets, fees or billing lines through a `HashMap` or `HashSet`. The maps in the classes that this line wrote anew were looked through: they only look things up. Older ones in `MSPReconcile`, `TeleplanSubmission.jsp` and `edit-view.jsp` were not judged.
- No wrong flowsheet rows exist in clinics: the faulty state was never published before the repair.
- `BcFeeResolver` is the one place that chooses a fee. `BcFeeScheduleService.add` and `takeOver` lock the row `_admin.billing` of `secObjectName`; not tested with two sessions on MariaDB.
- MSP and Teleplan files must stay the same to the byte. The remittance import was compared with the old class on 5,500 random lines: no difference.
