<!--
SPDX-FileCopyrightText: 2026 CARLOS Contributors
SPDX-License-Identifier: CC-BY-4.0
-->
# eForms and the remaining form pages: state of the move to Spring MVC

Two commits on top of `5d85f15cabb`, branch of the worktree `next-eform`: `aff3126de67` (library) and `71c88adef06` (eForms of a patient). There is no unfinished code and no draft: portions 3 and 4 below are **not begun**. Nobody else has read the two commits yet.

## Finished

1. **Library and administration** (`aff3126de67`): `HtmlEdit`, `HtmlUpload`, `ImageUpload`, `DelEForm`, `RestoreEForm`, `DelImage`, `DisplayImage`, `AddGroup`, `AddToGroup`, `RemoveFromGroup`, `DeleteGroup`, `ManageEForm`, `ViewVisualEFormEditor`, `EFormLogError`, `RtlPreventions`, `ApConfigLookup`. Now in `eform/web` and `eform/service`.
2. **eForms of a patient** (`71c88adef06`): `AddEForm`, `OpenEFormByName`, `RemEForm`, `UnRemEForm`, `SaveEFormAsEDoc`, `DownloadEFormPdf`, `PrintPDF`, `LetterAddresseeSearch`, `EFormAttachDocs`, `UploadEFormAttachment`, `ViewEFormAddData`, `ViewEFormPage`, `ViewEFormShowData`, and the field notes.
   - Pages: `eform/web/EFormLibraryPageController`, `EFormListController`, `EFormDisplayController`; remove and restore: `PatientEFormController`; attachments: `EFormAttachmentController` with `EFormAttachmentService`; field notes: `FieldNoteController` with `commn/service/FieldNoteService`.
   - Saving: `eform/actions/AddEFormController` (one handler, POST `/eform/addEForm`). `EFormSubmission` reads the posted fields and restores the carried signatures and texts; `EFormSubmissionService` stores (one transaction for the form, one for what its template writes into the chart); `EFormFollowOnSteps` and `PromisedTickler` read what the user wants next; `EFormResultPageComposer` makes the PDF and names the page.
   - `ApprovedEFormPdfController` holds the two addresses that go on with an incomplete PDF.

Changed behaviour: `differences/eform.md` (eform-1 to 15) and Dnew-eform-1 to 5 in `docs/spring-mvc-migration.md`. Addresses that went: `/eform/manageEForm`, `/eform/eFormAttachmentForm`, `fieldnotereportdetail?method=download` (`src/test/resources/mvc/moved-operations.tsv`).

## Open, in this order

### 3. The five servlets of the eForm PDF (not begun)

All in `eform/util/`, declared in `web.xml` from line 726 on. Wanted: controllers at the same addresses with a declared right, and answers that stay byte for byte (status, headers, text of `sendError`).

| class (lines) | address | what must stay |
|---|---|---|
| `EFormPDFServlet` (948) | `/eform/createpdf`, GET and POST | checks `_eform` r for the patient of `demographic_no`. Parameters `multiple`, `__title`, `__template`, `__cfgfile`, `__numPages`, `postProcessor`, `__cfgGraphicFile`, each with the page number as suffix, come from installed forms. 400 "Invalid growth graph layout." and "Invalid PDF template.", 500 for a missing file. Checks the PDF before the first byte |
| `EFormBrowserRenderPageServlet` (305) | `/EFormViewForPdfGenerationServlet` | only from the machine itself, with `browserRender=true`, `fdid`, a render token and `providerId`; rights of the provider in the token |
| `EFormRenderSignatureServlet` (273) | `/EFormSignatureViewForPdfGenerationServlet` | the same, for one signature |
| `EFormRenderAssetServlet` (250) | `/EFormImageViewForPdfGenerationServlet` | `imagefile`, subfolders, the legacy CSS flag; also the page of a signed-in user |
| `EFormApCacheForPdfGenerationServlet` (314) | `/EFormApCacheForPdfGenerationServlet` | `oscarAPCacheLookupType`; 422 with the text of the failure, no answer after the first byte |

- The four render addresses are asked by the PDF browser without a session. `LoginFilter` lists them, and they need `@PublicPage` with their own check, or the reason in `@RequiresSignIn`. Read `EFormRenderLoopbackSupport`, `RendererLoopbackOrigin` and `EFormRendererRequestAuthorization` first (`LoginFilter` lines 241 and 311). Never make one of them broader.
- **Trap:** `HttpMethodGuardFilter` takes a name that begins with `create` for a write. `/eform/createpdf` is in `OTHER_SERVLETS` (line 372). Without an entry there a GET answers 405.
- `efmPrintPDF` forwards to `/eform/createpdf` with attributes of the request; the target has to take a forward by POST as well.
- Names in other places: `web.xml`, `LoginFilter`, `HttpMethodGuardFilter`, `RenderLogRedaction`, `EFormBrowserPdfService`, `DisplayImageController`, `scripts/`, firewall rules, `docs/testing/release-2026.08-verification.json` (path of `EFormPDFServlet`), `.github/spotbugs/spotbugs-exclude.xml` lines 417, 422 and 737 (owner).
- Give `EFormPDFServlet` a thin controller first and move the drawing into a class of its own without changing it.

### 4. Form pages (not begun)

None of these addresses may lose a parameter without all its callers. Decided grouping, not tried:

| class | today | wanted |
|---|---|---|
| `form/FrmController` | GET and POST `/form/formname`; `submit` chooses save, exit, autosave, print, graph | POST `/form/SaveForm`, `/form/SaveFormAndClose`, `/form/SaveFormAndPrint`; the buttons `printAll` post to `/form/createpdf`. 69 pages and `form/formScripts.js` use it. Autosave (`submit=autosaveAjax`, `quickSaveForm`) and its scripts in a commit of their own. For the branch `update=true` a search in `form/` finds no caller; look once more, then take it out |
| `form/pageUtil/FrmFormController` | POST `/form/SubmitForm` | `/form/SubmitForm` (save) and `/form/SubmitFormAndExit` |
| `form/FrmBCAR2020Controller` | GET and POST `/form/BCAR2020`, `method=save`, `saveAndExit`, `print` | `/form/BCAR2020` (page), `/form/BCAR2020Save`, `/form/BCAR2020SaveAndExit`, `/form/BCAR2020Print` |
| `form/pageUtil/FormForwardNamedController` | `/form/forwardname`, with `saved=true` for the page after a save | `/form/forwardname` and `/form/FormSaved` |
| `form/pharmaForms/formBPMH/web/BpmhFormRetrieveController` | `/formBPMH` with `method` | `/formBPMH` stays (GET, frozen, only `demographic_no`), `/formBPMHSave`, `/formBPMHReview`, `/formBPMHPrint` |

- **Trap:** `NativeFormRouter.claim` and `FormViewRoutes.RESERVED_FORM_ACTIONS` must know every new writing address in the same commit. If not, a form is taken for a page of that name.
- Firewall rules 1099, 1146, 1202 and those in REQUEST-901 name the old addresses and need the new ones.
- Frozen (`tables/frozen.tsv`): `/form/forwardshortcutname`, `/form/SetupForm`, `/form/*`, `/formBPMH`.
- Patient checks stay as they are. `FrmForm`, `FrmBCAR2020` and `BpmhFormRetrieve` ask `_form` and `_demographic` for the patient in the handler, `FrmController` asks `_form` in general and again for the patient, `FormForwardNamed` asks `_eChart` in general and `_form` for the patient.
- Writes without one transaction (`src/test/resources/mvc/unfinished-writes.txt`, lines with `form.`): `FrmController.saveRecord`, `FrmFormController.appendMeasurements` and `write2MeasurementTable`, `SetupFormPageService.addMeasurements`, `BpmhFormRetrieveController.submitSnapshot`; several transactions: `SetupFormPageService.show`.
- `BpmhFormRetrieveController` keeps the posted form in a field. A controller serves all requests with one object, so this has to go into a form class.

Faults to repair with these pages, each with a test that fails first:
- DEF-095: a missing field or an unreadable number answers 500 instead of 400 (`FrmFormController`, `FrmBCAR2020Controller.persistForm` and `print`).
- DEF-096: growth charts: after a cancelled "Save", "Save and exit" saves and stays open (`form/formGrowth0_36.jsp:144-152`, `form/formGrowthChart.jsp:183-191`).
- DEF-081: Print does nothing on pages with `formScripts.js`, because a field with the name `submit` hides the function of the form (`form/formScripts.js:31-42`).

### 5. Small

- `EFormUtil` still fetches its own services, and `addEFormValues` catches a failure of the database; the commit fails then all the same.
- `EFormLibraryPageController` and the pages of `eform/` still have code in JSPs (`src/test/resources/policy/unfinished-pages.tsv`).
- `scripts/coverage/floors` and `scripts/coverage/evidence` name deleted and moved classes; to be made new at the end by the owner.

## Decisions, and why

- Installed eForms are data of the clinic. Every address, parameter and answer that a form can name stays: see `docs/eform-oscar19-compatibility.md` and `EFormPageAddressesUnitTest`.
- A refusal before the form is stored is a text and never an empty form page, because there is no stored form to show, and its status is never 2xx: the OSCAR 19 Rourke 2014 form sends in the background and then goes on.
- After the storage has begun the page cannot send again (`EFormSubmissionGuard`), because the template would write into the chart twice. The 409 names the missing step.
- What a template writes into the chart is a transaction of its own, after the form. A failure there must not lose the form.
- `efmPrintPDF` with an unknown `submit` answers 400. `printAll` had no caller.
- No new check for a single patient was added anywhere; the ones of the release stay.

## Decisions of the owner

- `.github/spotbugs/spotbugs-exclude.xml` names methods that are gone: line 308 `eform.upload.ImageUploadController#withUploadedFiles` (remove), line 407 `eform.actions.DelImageController#execute` (now `EFormImageLibraryService`; look whether it is still needed).
- DEF-106: may five old page names that installed eForms open be added to `LegacyPageRedirectFilter`? They answer 404 today.

## Traps

- Do not call `EFormSubmissionService.writeIntoTheChart` twice for one stored form.
- In a test with mocks build the service with `TransactionalServices.around`; `SubmittedEForm` in `eform/actions` does it. `saveEFormAsEDoc` is called with three arguments, the last one `null` for a first try: a stub with two does not match.
- `EFormDataDao.find(int)` and `find(Object)` are two methods. A stub for one does not answer the other.
- The line of `AddEFormController` in `scripts/lib/server-log-baseline.tsv` takes any line number, but the class and the exception have to stay.
- `MovedOperationsUnitTest` finds rule 5001 for every address below `/eform/`: it is an example in a comment.
- After a change of an address or a handler: `mvn test -Dtest=PageRouteTableUnitTest,PageDataUnitTest -Dcarlos.updateRouteSnapshot=true`; read the difference before the commit.

## Tests

- Library: 81 classes, 1,110 tests, 0 failed; 263 Node tests, 0 failed.
- eForms of a patient, on the tree of the commit: 59 classes, 1,025 tests, 0 failed (all of `eform/actions` and the new classes in `eform/web`, the services with H2, `MutatorActionGetRejectionContractUnitTest`, the route, page, bean and write lists); 70 Node files, 814 tests, 0 failed. Checkstyle, `check-encoder-null-safety`, page addresses and "no Struts" pass. `release-scope-audit.py --inventory-only` finds no missing test.
- `MessageApostropheUnitTest` had two failures before this work, not caused by it: `ConsultationController` (`msgDateNotRead`) and `CdmReportTextComposer` (`msgFrequencyOfRelevantTests`, `msgNbOfPatientsIs`). Not run again after the second commit.

**Never checked:** the whole suite with both commits; `eform/util` and `eform` as whole packages after the second commit; the packaged WAR; any browser; the firewall on the real engine (only comments changed there); MariaDB with two connections (`EFormSubmissionService`, `EFormLibraryService`, `EFormGroupService`, `EFormAttachmentService`, `FieldNoteService`); CodeQL, Semgrep and SonarCloud.

Browser checks to run first: all that begin with `eform-`, `gap-encounter-eform-`, `gap-encounter-fieldnote-`, `double-submit-eform`, `calendar-eform`, `fixture-eform-toolbar`. Most important: `double-submit-eform`, `eform-print-save`, `eform-signature-data-uri`, `eform-open-linked`, `eform-template-outputs`, `gap-encounter-eform-edoc-approval`, `eform-toolbar-fax-recipient`, `eform-apcache-renderer`.
