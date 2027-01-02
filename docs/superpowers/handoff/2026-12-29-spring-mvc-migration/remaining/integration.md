<!--
SPDX-FileCopyrightText: 2026 CARLOS Contributors
SPDX-License-Identifier: CC-BY-4.0
-->
# integration: sign-in pages, ONE ID, MCEDT, hospital reports (HRM), OLIS, SMART, eReferral, DHDR, laboratory reports

Two lines, both on 858c09c435c. Both compile (main and tests).

- **First set**, head db13d638ca9: 40 commits, reviewed twice, code approved. The last commit is the table `persistence-ownership.tsv`, made with its generator.
- **Second set**, head d1627796523: 11 commits on b58f6e462de (a commit of the first set). Laboratory reports, windows of the Inbox, filing for colleagues, fax recipients, uploads of laboratory files. **Reviewed once on 31 December, without a finding; only its tables of addresses were checked by tests.**
- The two join with conflicts in three files only: the index `differences.md` (keep both lines), `page-routes.tsv` and `page-data.tsv` (take one side, then write them anew: `mvn test -Dtest=PageRouteTableUnitTest,PageDataUnitTest -Dcarlos.updateRouteSnapshot=true`).

## Converted

Every page of these areas has a controller by feature with constructor injection, one address and one declared right for each operation, and its writes in services. The one class of the older form in `integration`,
`hospitalReportManager` and `login` is `Login2Action`; it stays until the Spring Security step, because `carlos-ctl` calls its address. Changed behaviour: `differences/integration.md`, `differences/integration-2.md`.

## Open, the most important first

1. **Run the tests of the second set.** The test classes named in `differences/integration-2.md`, then the complete suite. Run on the first set after its last repairs: only the compile and the address tables.
   Its last test run had 4 failures in 3376 tests; they are repaired, but these classes were not run again: `Batch9bCharacterizationTest`, `OneIdAccountUnlinkUnitTest`, `DhdrSettingsActionsUnitTest`, `ResponseDefaultsFilterUnitTest`.
2. Tests that show the older defect (they must fail without the repair) were not run for DEF-237, DEF-243, DEF-244, DEF-250 and Dnew-integration-2-3.
3. Coverage floors in `scripts/coverage/floors` still name controllers that are gone (MCEDT, HRM, SMART, ONE ID, eReferral, DHDR, OLIS, laboratory, `LoginResourceAction`, `OutcomesDashboardUtils`).
4. Classes that still fetch their services themselves: `HRMUtil` (deferred from Helper D `dc4a4e89e` because `inboxhub/inboxdata/HrmInboxVersionsIntegrationTest.java:427-428` calls `HRMUtil.listHRMDocuments*` statically; convert to `@Service`/injected helper once `inboxhub/**` is unblocked — `src/main` callers: `chartspace/HrmBlockLoader`, `documentManager/actions/AttachmentPickerController`, `documentManager/DocumentAttachmentManagerImpl`, `documentManager/TicklerAttachmentService`, `eform/web/EFormListViewModelAssembler`, `email/util/EmailNoteUtil`, `encounter/pageUtil/EctDisplayHRMController`, `hospitalReportManager/view/HrmReportController`, `lab/ca/on/HRMResultsData`, `managers/ConsultationManagerImpl`, `managers/EformDataManagerImpl`; `src/test` callers: `Batch3bCharacterizationTest`, `Batch7CharacterizationTest`, `AttachmentWindowUnitTest`, `AttachDocumentJspIntegrationTest`, `EmailNoteUtilUnitTest`, `EctDisplayHRMControllerUnitTest`, `EctDisplayStoredTitleEncodingUnitTest`, `HrmRoutingAndDisplayUnitTest`, `HrmUnreadableReportListUnitTest`, `HrmReportControllerUnitTest`, `HrmInboxVersionsIntegrationTest`, `ConsultationManagerUnitTest`), `HRMPDFCreator`, `HrmPageNoticeLoader`, `HRMFixMissingReportHelper`,
   `DelegateFactory` of MCEDT (plan: one service for the connection, injected), and the helpers in `lab` and `mds` (`CommonLabResultData`, `Hl7textResultsData`, `MrpRoutingService`, `MDSResultsData` and others).
5. Older controllers left in `lab`, `mds` and `fax`; they belong to the documents module: `FaxController`, `ConfigureFaxController`, `ManageFaxesController`, `InsideLabUploadController`, `ViewInsideLabUploadController` (joins the one before),
   `CreateHl7LabLabelController`, `SubmitLabByFormController` (goes to `LabEntryController`), `ViewLabBcIndexController`, `ViewLabBcReportController` (go to `PathNetReportController`), `ViewLinkReqController`, `ForwardingRulesController`,
   `ViewSelectProviderController`, `ReportReassignController`.
6. `FhirSmartTerminalServlet` stays a servlet: a published SMART/FHIR address.
7. The locks of `HrmCategoryDaoLockIntegrationTest` and `OlisPollingIntegrationTest` were not tried on MariaDB with two connections. The MariaDB job of GitHub runs both classes.

## Browser checks to run

None ran on either line. Those in `scripts/playwright-suite.json` for the MCEDT mailbox, HRM (viewer, categories, configuration), OLIS search, ONE ID administration, sign-in, laboratory report viewer, PathNet, macros and fax recipients. Use local stand-ins only.

## Decisions of the owner

- The older MCEDT interface (`DEF-255`) is **retired** on `claude/fervent-wozniak-c3t9dk` (`2ad51a862a` merge); `mcedt/mailbox/` remains and Administration links directly to `/mcedt/kaimcedt`. Remaining question: may the MCEDT pages answer in Ontario only, as HRM and OLIS do? Proposal: yes.
- `/dhir/submit` ends every submission as "not submitted", because nothing sets the session values that it needs (DEF-238). Proposal: an own issue, with a trial against the test system.
- Translate the texts of the MCEDT mailbox, ONE ID recovery and the upload of the sign-in agreement? They are English only.
- `.github/spotbugs/spotbugs-exclude.xml` has two dead entries (`PrintHRMReportController#execute`, `LoginResourceAction`); `docs/testing/release-2026.08-node-cases.json` may need `scripts/mcedt-service-routes.test.js`.

## Traps

- `docs/security/cleanroom/**` still names `/admin/smart/revokeGrants` and `/ereferral/downloadPdf`. These files are sealed: do not edit them.
- Upload addresses for laboratory programs (`/lab/newLabUpload`, `/lab/CMLlabUpload`, `/lab/labUpload`) are a published contract. The file is taken from the field `importFile` only.
- `LoginAgreementService` is created at start, not on first use; the controllers take beans that a clinic may not use as `ObjectProvider`.
