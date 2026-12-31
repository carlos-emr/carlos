<!--
SPDX-FileCopyrightText: 2026 CARLOS Contributors
SPDX-License-Identifier: CC-BY-4.0
-->
# Common parts: declared rules, following a request, writes in one transaction

Final head of the declared rules: `ec29624007386877c59d51b51a35397efd4671c1` (contains the writes and the tracing). How to use each part
is in `docs/web-pages.md`: "Rules for the values", "Following a request", "Writes". This note says what is left.

## Done
- **Declared rules**: `@Valid` on a form checks `@NotBlank`, `@Size`, `@WholeNumber` and own rules before the handler runs (Hibernate Validator).
  In use: DxResearchForm, DxResearchQuickCodeListForm, NewImmunizationSetForm, RevokeSmartGrantsForm, DemographicAccessoryForm.
- **Following a request**: every request has one number. It is on the error page, in the log and in `requests.log`.
- **Writes**: `ControllerWritesUnitTest`, `BeanLookupsUnitTest` and `TransactionDemandsUnitTest` hold what is not repaired. Example to copy:
  `ReportProviderListService` with `DbManageProviderController`.
- **Uploads**: `TemporaryUpload` opens files through `PathValidationUtils` (commit 9101045cce4). Whether the CodeQL alert is gone shows only the next scan.

## Open, the most important first
1. **Writes without one transaction: a failure in the middle leaves half of the work stored.** `src/test/resources/mvc/unfinished-writes.txt` names each
   method. With Ontario billing, MCEDT, chart, prescriptions and administration joined, 194 lines are repaired, 389 stay and 47 are new:
   - 33 are old gaps under the new name of a class (appointment types, INR bills, documents of the note browser, consultation institutions and
     specialists, measurements, flowsheets, provider preferences, template codes of the schedule, scratch pad).
   - 14 have no old line and nobody has looked at them yet. The module has to repair them, or to say in the test why they are right (`IN_STEPS`,
     `COVERED_OTHERWISE`): `AppointmentGroupService.book` (2) and `.add`, `AnnualReviewController.store`, `AntenatalPlannerController.store`,
     `MessagingManagerImpl.setStatusOfMessage` and `.setStatusOfMessages`, `RxAllergyService.inactivateAllergy`, `ManagedFlowsheetLoader.load`,
     `PrivilegeChangeNotificationService.privilegesChanged`, `MohReportImportService.importStored`, `ConsultationRequestPersister.create`,
     `FlowsheetDefinitionService.copyOf`, `TicklerStatusService.setStatus`. The test says too much where a flag decides, so read before you repair.
   Classes with the most lines: ManageTeleplanController 23, ManageDocumentController 13, GenTaController 12, MeasurementTemplateFlowSheetConfig 11,
   ContactController 11, DemographicUpdateController 9, CaseManagementEntryController 9, DemographicAddRecordController 8, AddEditDocumentController 7,
   FlowSheetCustomController 7, EncounterDraftService 7, ProviderManager2 6, MessagingManagerImpl 6, BillingSaveBillingController 6. The file has all.
2. **Classes that fetch their beans themselves** (`SpringUtils.getBean`): `classes-that-fetch-beans.txt`, class by class; 12 fewer after the join.
3. **Checks still written by hand in controllers.** For each form: move what is missing, too long, not a number, out of range or does not fit together to
   the form class. Rights, questions to the database and what depends on the user stay in the controller, rights before `problems.hasErrors()`. Keep
   limits, order and texts. Typed fields without a `BindingResult` answer a typing mistake with a bare 400 page and the entry is lost:
   `ScheduleTemplateCodeForm.bookinglimit`, `WeekSettingForm` (year, month, day), perhaps `RecurrenceForm.everyNum`.
4. **500 for a malformed value**: `MsgCreateMessageController` lets the `NumberFormatException` of `ContactIdentifier` go for a recipient such as `1-x`.
   The page never sends one. Found by reading the 99 handlers of the joined modules that take a form; nothing else found, and no 403.
5. **Joining demographics**: its `DxResearchController` is the one to keep. Both handlers take the form with `@Valid` and then a `BindingResult`, and refuse
   malformed input directly after the right for the patient. `addFromQuickCodeList` takes `DxResearchQuickCodeListForm`.
6. **Own references**: a handler that makes up its own incident number for a user takes `RequestNumber.current()`.

## Not run
- The whole test suite, CodeQL, Semgrep and SonarCloud on the joined state; every browser check of these three parts.
- The complete recording of the Maven checksums. Everything downloaded up to the first compile, 1,229 of 1,428 files, equals the list. The new
  files also equal the mirror. Before a release: `python3 scripts/maven_trusted_checksums.py record carlos --check-mirror`.
- In a browser or on an installed package: the reference of an error page finds its trace with `carlos-ctl logs`; `requests.log` appears after a full
  hour, belongs to `carlos:adm` and has no value of a request in an address; a browser check of each of the five forms with a wrong value.

## Decision of the owner
- How long are the files of past days of `csrf.log` and `waf.log` kept? Nothing deletes them today.

## Traps
- Never paste new lines into `unfinished-writes.txt` only to become green. `-Dcarlos.shortenLists=true` takes repaired lines off,
  `-Dcarlos.renameInLists=true` is for new names only and refuses more new lines than old ones.
- When two branches changed these lists, keep the lines that both have, then run the tests: they name the rest.
- `page-routes.tsv`, `page-data.tsv` and `jsp-raw-scriptlet-baseline.txt` are written by their tests, never merged by hand.
- A repair of a caller named in `HOLDING` of `TransactionDemandsUnitTest` needs its entry removed in the same change.
- git can take a deleted form for a renamed one: after a merge look whether rules landed in a form that has nothing to do with them (`RxReactionForm`).
- An argument `@RequestParam Map` stops the start of CARLOS. Read fields by name in a form class (`BillingFormServiceCodeInput.read`).
