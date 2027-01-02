<!--
SPDX-FileCopyrightText: 2026 CARLOS Contributors
SPDX-License-Identifier: CC-BY-4.0
-->
# SonarCloud: what is repaired, what is wrong, what is left

The owner, 31 December: "we need to keep clearing sonarcloud unless it is wrong". The first verdict on this pull request (commit cd744848d34) failed on one point, reliability C on new code. Security, maintainability, duplication and hotspots passed. It listed 7,763 findings, 9,232 before the first joins. **There is no newer analysis**: SonarCloud runs only after a green Java suite, and the head has not had one since.

## Repaired: the 15 that held the gate

- Ten labels without a field and one table without headings in the MCEDT mailbox pages.
- One value in the session that cannot be stored with it (`ActionUtils`). It is a small record now.
- Three "null pointer" findings in `AutomaticDownloadController` and `AutomaticUploadController`.

## Wrong: for the owner to mark as false positives, if SonarCloud still names them

- **`S2259` in `AutomaticDownloadController` and `AutomaticUploadController`** (three places). Each caller asks for a current file under the same lock before the step starts, so the value cannot be null. The checked file is handed to the step now, which reads more clearly; no user could meet the fault.
- **Labels without text** (`Web:S6853`) at `billingCodeNewSearch.jsp:68`, `billingDigNewSearch.jsp:68`, `billingReferCodeSearch.jsp:67` and `IssueSearch.jsp:146`: the text of each label comes from `<carlos:encode>`, which SonarCloud does not read.

## Left, in this order

1. Read the verdict on the head after the joins (`python3 tools/sonar.py fetch`, then `list`; the script is in `patches.tar.xz`). Several modules are joined that SonarCloud has never seen.
2. Bugs first (reliability), then vulnerabilities, then the long list of maintainability by rule. The 37 findings marked "fault" in the entry of chart notes come with its conversion ([chart.md](chart.md)).
3. The labels and headings of ten Ontario billing pages are done (31 December 2026); `FieldNames.missingOn(page)` names the fields of a page that a screen reader cannot name. Use it in other page tests, too.
4. `UpdateController.java:88` keeps a similar value in the session under a `NOSONAR` that is older than this work.
5. Most findings in pages go with the rewriting of the pages ([pages.md](pages.md)); repairing them twice is a waste.

## Small repairs (status updated 1 January 2027)

Settled in Phase 3C (or confirmed already clean on HEAD):
- `S5841` (last remaining SonarCloud BUG from `cd744848d34`): `StandardControllerUnitTest:488`, added `.isNotEmpty()`.
- `S8688`: `ProgramReportController:93`, `LocalDate.now(ZoneId.systemDefault())`.
- `S5852`/`S5998`: `FormProseWafExclusionRegressionTest:106` (linear `scriptPath` extraction) and `PageServletTomcatIntegrationTest:321` (linear `Pattern.matcher`).
- `javascript:S2703` BLOCKERs in `newCaseManagementView.js`: confirmed all 5 variables (`windowprops`, `issueNoteUrls`, `size`, `text`, `params`) are already declared locally on HEAD.
- `S6813`: `AntenatalRiskConfigService` and `DrugRefUpdateService` (and their controllers) confirmed already free of `@Autowired` field injection on HEAD.

Still open (awaiting next live SonarCloud analysis after CI's Java suite finishes):
- `S3516`: `EctDisplayAllergyController`, `-Msg-`, `-PatientDoctor-`, `-Pregnancy-` and `-TicklerController`: `getInfo` always returns `true`. Decide in the base class `EctDisplayController` whether the result has a meaning.
- `S6853`/`S6844`: `EditFlowsheet.jsp:645`, a link used as a button. `sent.jsp:208`.
- `S6813`: four `@Autowired` fields in `managers/PharmacyManager` (two test classes outside Phase 3C call `new PharmacyManager()` reflectively: `PharmacyManagerUnitTest:70`, `RxPharmacyDaoTransactionIntegrationTest:580`).
- Names and small forms: `PartNames`, `AddEditHtmlForm.setFunctionid`.
- By rule, mechanical: `S1186`, `S5361`, `S2629`, `S1117`, `S125`, `S3457`, `S1854`, `S1068`, `S1161`, `S1172`. Leave `S1192` and `S3776` to the conversion of the class or page they are in.

## SpotBugs

At 7db33645ea6 it was red with four alerts about paths (`BackupFileLoader`, `ServerLogLoader`). All four are wrong: the directory comes from the settings of the clinic, and a name from a request goes through `PathValidationUtils`. The methods say so now with `@SuppressFBWarnings` and a comment, as the project wants it, and so do two notices about upper and lower case. What is left are `STRUTS2_ENDPOINT` notices for classes in the old form (a method `execute` that gives back a `String`); they go away with the last classes in the old form ([README](README.md)).
