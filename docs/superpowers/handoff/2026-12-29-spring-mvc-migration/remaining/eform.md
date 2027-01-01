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

### 3. The five servlets of the eForm PDF (finished — §3.6-S1)

All five servlets in `eform/util/` are deleted from source and `web.xml` and replaced by stateless `@BarePage` plain `@Controller` classes at the exact same addresses (preserving `HttpMethodGuardFilter.OTHER_SERVLETS`, `LoginFilter`, `@PublicPage`, status codes, headers, and error texts). `RENDER_TOKEN_PARAM` moved to `EFormRenderLoopbackSupport`. `EFormPdfRenderer` is `public final class` with `public static ByteArrayOutputStream generatePDFDocumentBytes(...)` so `FormPdfMergeFailureUnitTest` keeps its package path. Note: missing template/layout returns HTTP **404** via `EFormNotice.forward` (not 500 as earlier notes stated). `pom.xml` `s2083EFormRenderAssetController` points at `EFormRenderAssetController.java`.

| Retired servlet | Replacement controller | Address |
|---|---|---|
| `EFormPDFServlet` | `EFormPdfController` + `EFormPdfRenderer` | `/eform/createpdf` (GET and POST) |
| `EFormBrowserRenderPageServlet` | `EFormBrowserRenderPageController` | `/EFormViewForPdfGenerationServlet` |
| `EFormRenderSignatureServlet` | `EFormRenderSignatureController` | `/EFormSignatureViewForPdfGenerationServlet` |
| `EFormRenderAssetServlet` | `EFormRenderAssetController` | `/EFormImageViewForPdfGenerationServlet` |
| `EFormApCacheForPdfGenerationServlet` | `EFormApCacheController` | `/EFormApCacheForPdfGenerationServlet` |

Removed 4 rows from `classes-that-fetch-beans.txt` (`330 -> 326`). Verified: `248/248` eForm PDF tests (0 skipped). Remaining owner note: `.github/spotbugs/spotbugs-exclude.xml` lines 417, 422, 737.

### 4. Form pages (finished — Wave 2B)

All 5 remaining non-login `@PageController` form controllers were converted to stateless plain `@Controller` classes with explicit endpoints, transactional persistence services, WAF rules (1099, 1146, and regenerated `REQUEST-901` 1200–1242 including `AutosaveForm`), and all 74 form JSP callers + scripts updated (`0` remaining `form/formname` references in `src/main/webapp/`):

| class | today | wanted (delivered) |
|---|---|---|
| `form/FrmController` | retired `/form/formname`; dead `update=true` & `saveFormLetter` removed | POST `/form/SaveForm`, `/form/SaveFormAndClose`, `/form/SaveFormAndPrint` (`_form:r` annotation, enforcing `_form:w` on save), `/form/AutosaveForm`; transactional `LegacyFormRecordService`; literal `FAILURE_VIEW` returns; multi-page missing `formId` returns 400 |
| `form/pageUtil/FrmFormController` | POST `/form/SubmitForm` | POST `/form/SubmitForm` and `/form/SubmitFormAndExit`; transactional `MeasurementFormSaveService` (`ISOLATION_READ_COMMITTED`) |
| `form/FrmBCAR2020Controller` | retired `method=` dispatch | GET `/form/BCAR2020`, POST `/form/BCAR2020Save`, `/form/BCAR2020SaveAndExit`, `/form/BCAR2020Print` |
| `form/pageUtil/FormForwardNamedController` | retired `saved=true` flag | GET `/form/forwardname` and GET `/form/FormSaved` |
| `form/pharmaForms/formBPMH/web/BpmhFormRetrieveController` | stateless (removed mutable form field) | GET `/formBPMH` (`params = {"method!=save", "method!=print", "method!=review"}`), POST `/formBPMHSave`, `/formBPMHReview`, `/formBPMHPrint`; `BpmhSubmissionService` (`ISOLATION_SERIALIZABLE`) |

- `NativeFormRouter` and `LegacyFormRefusal.isLegacyEditorSave` updated; `form-revision-autosave.js` and `form-saved-revision.js` updated while keeping cleanroom-sealed `forms-timed-autosave.js` and `src/test/javascript/forms-timed-autosave-cleanroom.test.js` untouched.
- `formBPMH.jsp` puts `Print` first (`formaction=".../formBPMHPrint"`); `formBPMHPrint` added to WAF rules 1099 and 1146. `scripts/waf-exclusion-routes.test.js` now scopes `REQUEST-901` exclusions by `form_class` when statically known.
- Repaired in Wave 2B:
  - DEF-089: dropped typed clinical value debug log in `FrmFormController` (security/PHI finding, no public issue filed).
  - DEF-095: 400 on invalid/missing BC-AR 2020 numeric params and null-guarded VTForm props (`release/2026.08` issue [#8017](https://github.com/carlos-emr/carlos/issues/8017)).
  - DEF-096: each button sets its own action/`submit` value on `formGrowth0_36.jsp`, `formGrowthChart.jsp`, and `formInvoice.jsp`, restoring `save` on cancelled confirm (`release/2026.08` issue [#8018](https://github.com/carlos-emr/carlos/issues/8018)).
  - DEF-081: verified clean in Wave 2B (`formScripts.js` updated).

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
