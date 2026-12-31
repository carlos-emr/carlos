<!--
SPDX-FileCopyrightText: 2026 CARLOS Contributors
SPDX-License-Identifier: CC-BY-4.0
-->
Patch `integration-next.patch` applies to db13d638ca9528db38fc40a042342bc59cad1be8.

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
2. **Apply `integration-next.patch`** (written, never compiled). It holds what the second review asked for:
   - a double click on "Save" stores a new HRM category twice (`HrmCategoryService.saveCategory`): `FormSubmissionGuard`;
   - the message at the patient field of the OLIS reports does not help somebody who typed a health card number (`consentReport.jsp:73`, `transactionLog.jsp:63`): new text in five languages;
   - `PageControllerWiringUnitTest` looks at services that start with the server, not only at controllers;
   - lines of `tables/later/integration.tsv` that allowed any difference now name it;
   - `HrmCategoryServiceIntegrationTest` gets "Dao" in its name, so that the MariaDB job of GitHub runs it. `OlisPollingIntegrationTest` is in that job already. Neither lock was tried on MariaDB with two connections yet.
3. `AutomaticUpload.java:81`: `isFinished()` ignores `stopped`. If the last claim file was sent but could not be moved, the page says both that the sent files have left the outbox and that this one is still there. Repair: `!stopped && ...`, with a test.
4. Tests that show the older defect (they must fail without the repair) were not run for DEF-237, DEF-243, DEF-244, DEF-250 and Dnew-integration-2-3.
5. Coverage floors in `scripts/coverage/floors` still name controllers that are gone (MCEDT, HRM, SMART, ONE ID, eReferral, DHDR, OLIS, laboratory, `LoginResourceAction`, `OutcomesDashboardUtils`).
6. Classes that still fetch their services themselves: `HRMUtil` and `HRMPDFCreator` (used by the chart, documents, consultations, eForms and e-mail, so one change for all), `HrmPageNoticeLoader`, `HRMFixMissingReportHelper`,
   `DelegateFactory` of MCEDT (plan: one service for the connection, injected), and the helpers in `lab` and `mds` (`CommonLabResultData`, `Hl7textResultsData`, `MrpRoutingService`, `MDSResultsData` and others).
7. Older controllers left in `lab`, `mds` and `fax`; they belong to the documents module: `FaxController`, `ConfigureFaxController`, `ManageFaxesController`, `InsideLabUploadController`, `ViewInsideLabUploadController` (joins the one before),
   `CreateHl7LabLabelController`, `SubmitLabByFormController` (goes to `LabEntryController`), `ViewLabBcIndexController`, `ViewLabBcReportController` (go to `PathNetReportController`), `ViewLinkReqController`, `ForwardingRulesController`,
   `ViewSelectProviderController`, `ReportReassignController`.
8. `FhirSmartTerminalServlet` stays a servlet: a published SMART/FHIR address.

## Browser checks to run

None ran on either line. Those in `scripts/playwright-suite.json` for the MCEDT mailbox, HRM (viewer, categories, configuration), OLIS search, ONE ID administration, sign-in, laboratory report viewer, PathNet, macros and fax recipients. Use local stand-ins only.

## Decisions of the owner

- Retire the older MCEDT interface (DEF-255)? Proposal: yes, in a pull request of its own. May the MCEDT pages answer in Ontario only, as HRM and OLIS do? Proposal: yes.
- `/dhir/submit` ends every submission as "not submitted", because nothing sets the session values that it needs (DEF-238). Proposal: an own issue, with a trial against the test system.
- Translate the texts of the MCEDT mailbox, ONE ID recovery and the upload of the sign-in agreement? They are English only.
- `.github/spotbugs/spotbugs-exclude.xml` has two dead entries (`PrintHRMReportController#execute`, `LoginResourceAction`); `docs/testing/release-2026.08-node-cases.json` may need `scripts/mcedt-service-routes.test.js`.

## Traps

- The register on the joined branch has integration-49 and longer texts of integration-2, -6 and -9; these lines lack them. Keep them, and set the index to "integration-1 to integration-56" with the patch.
- `docs/security/cleanroom/**` still names `/admin/smart/revokeGrants` and `/ereferral/downloadPdf`. These files are sealed: do not edit them.
- Upload addresses for laboratory programs (`/lab/newLabUpload`, `/lab/CMLlabUpload`, `/lab/labUpload`) are a published contract. The file is taken from the field `importFile` only.
- `LoginAgreementService` is created at start, not on first use; the controllers take beans that a clinic may not use as `ObjectProvider`.
