<!--
SPDX-FileCopyrightText: 2026 CARLOS Contributors
SPDX-License-Identifier: CC-BY-4.0
-->
# Deliberate differences

Every change that a clinic, an administrator or a developer can notice is written down. The place that counts is the page
[`docs/spring-mvc-migration.md`](../../../spring-mvc-migration.md) with its three tables "Clinic users", "Administrators and packagers" and "Developers" (No., Before, Now).

**How a number becomes a row there.** While a module is worked on, its differences have numbers of their own, such as `rx-1`, in `differences/<module>.md` and in `tables/later/<module>.tsv` (the
comparison of both versions reads them there). When the module is merged, each entry that somebody can notice becomes a row of the page with the next free number; an entry that
nobody can notice gets none. The rows are renumbered once, at the end. The older numbers with D come from one common list; the next free one is D168.

## Numbers that are rows already (D-number → row)

| Row | Number | Row | Number | Row | Number |
|---|---|---|---|---|---|
| 1 | D22, D47 | 27 | D15 | 53 | D80, D95 |
| 2 | D9 | 28 | D13, D133 | 54 | D75, D82 |
| 3 | D6, D52 | 29 | D38 | 55 | D85 |
| 4 | D7, D45 | 30 | D29, D42 | 56 | D86 |
| 5 | D12, D46 | 31 | D49 | 57, 58 | D88, D89 |
| 6 | D11 | 32 | D51 | 59 | D96 |
| 7 | D37, D44, D55 | 33 | D53 | 60 | D100 (STD-1) |
| 8 | D34 | 34 | D58 | 61 | D107 (SONAR-1) |
| 9 | D40 | 35 | D60 | 62 | D108 |
| 10 | D31 | 36 | D63 | 63 | D109 |
| 11 | D23 | 37 | D65, D97 | 64 | D104 (STD-5) |
| 12 | D1 | 38 | D66 | 65 | D110 |
| 13 | D36 | 39 | D64 | 66 | D103 (STD-4) |
| 14 | D48, chart-1 in part | 40 | D67 | 67 | D111 |
| 15 | D31 | 41 | D70 | 68 | D73, D117 (REQ-1) |
| 16 | D3 | 42 | D2, D61 | 69 | D74, D118 (REQ-2) |
| 17 | D4 | 43 | D10, D62 | 70 | D121 (REQ-5) |
| 18 | D57 | 44 | D68 | 71 | D122 (REQ-6) |
| 19 | D33 | 45 | D69 | 72 | D128 (SONAR-10) |
| 20 | D35 | 46 | D71 | 73 | D129 |
| 21 | D32, D94 | 47 | D72 | 74 | D130, D131 |
| 22 | D50 | 48 | D77, D78, D90, D91 | 75 | D132 |
| 23 | D43 | 49 | D21, D84 | 76 | D126 (STD-8) |
| 24 | D56 | 50 | D81 | 77 | D127 (STD-9) |
| 25 | D39 | 51 | D76 | 78 | D124 (REQ-8) |
| 26 | D41, D59 | 52 | D79, D83 | 79 | chart-f1 |

D54 is in the table of the addresses. Without a row, because nobody can notice them: D27, D28, D92, D93, D101, D102, D105, D106, D112 to D116, D119, D120, D123, D125.

## Open numbers: not repaired in the base

Each belongs to the module that owns the page. Look in the patch of the module first, some are done there.

| Number | Module | What happens |
|---|---|---|
| D5 | documents | `eform/uploadHtml` loses the subject and does not show why it refused |
| D14 | admin | the page posts the same value twice, as `functionId` and `functionid` |
| D16 | admin | the choice "print without asking" is never stored: six boxes without a value |
| D17 | rx | the stand-alone allergy search finds nothing: four boxes without a value, below `/rx/` and `/carlosrx/` |
| D18 | on-billing | the review of a bill is blank for a user without the right `_dxresearch` |
| D19 | chart | flowsheet and health tracker are a blank page if the patient is missing |
| D21 (rest) | admin | the size of the immunization grid has no upper limit |
| D24 | integration | nine addresses of the sign-out have no answer of their own for one of their results |
| D26 | all | a missing parameter gives a blank page with 200 |
| D30 | all | JSON answers name different character sets |
| R1 | maintainers | a fault that was there before (#7646): every change of a tickler overwrites its creation date, because the column says `ON UPDATE current_timestamp()`. Needs a migration |

## Entries of the modules without a row yet

They stand complete in these files. "Found, not changed" there is the list for the maintainers.

| File | Entries |
|---|---|
| [differences/admin-2.md](differences/admin-2.md) | admin-2-1 to admin-2-4 |
| [differences/bc-commn.md](differences/bc-commn.md) | bc-commn-1, bc-commn-2 |
| [differences/chart.md](differences/chart.md) | chart-1 (row 14 has a part of it) |
| [differences/documents.md](differences/documents.md) | documents, and the table of old page names of public eForms |
| [differences/filters.md](differences/filters.md) | filters-1 to filters-5: what changes when `HttpMethodGuardFilter` goes |
| [differences/group.md](differences/group.md) | GR-1 to GR-5: small repairs on the way |
| [differences/group-2.md](differences/group-2.md) | GR2-1, Dnew-group-2-1, Dnew-group-2-2 |
| [differences/integration.md](differences/integration.md) | integration-1 to integration-54; -14 and -16 to -46 come with the hospital reports, SMART, ONE ID, eReferral, DHDR, OLIS and the sign-in |
| [differences/integration-2.md](differences/integration-2.md) | Dnew-integration-2-1 to Dnew-integration-2-10 |
| [differences/on-billing.md](differences/on-billing.md) | on-billing-1 to on-billing-6 |
| [differences/rx.md](differences/rx.md) | rx-1, rx-2 |
| [differences/rx-2.md](differences/rx-2.md) | rx-2-1 |
| [differences/sonar.md](differences/sonar.md) | the table of changed translations; its other entries are rows |

The answers that changed in `admin`, `bc-2`, `demographic` and `documents` stand in the notes of these modules (`notes/`).

## Session expiry

D134. If a session ends after Spring checks access but before a protected handler reads the signed-in user, the affected pages refuse the request instead of failing with a null-pointer error. Reading the user never creates a session. The public-page lookup still allows an anonymous request. Covered by `AccessInterceptorUnitTest`, `CppPreferencesControllerUnitTest` and `MsgAdjustAttachmentsControllerTest`.

## Logging

D135. When an eForm template is missing, a parameter lookup or update logs only the numeric key used to look it up. Previously the error included the submitted ID or the form object. The lookup still returns an empty string and the update still stops. Covered by `EFormUtilUnitTest`.

D136. A bulk message update warns about invalid selections without copying the submitted text to the log. The failure count still includes every invalid selection. Covered by `MsgBulkOperationHelperTest`.

## Rich Text Letter

D137. When an imported letter starts its editor in the page head, the copy of `editControl2.js` in `release/` now places the editor and attachment button in the visible letter. Only the packaged copy had received this fix in #7843. `rtl-letter-editor.test.js` checks the placement. `EditControl2AssetRegressionTest` and `RichTextLetterPrintAssetRegressionTest` check that the two copies match.

D138. Imported Rich Text Letters that omitted the image helper could open with a blank editor. The editor requested a file absent from the package and tried to restore the saved letter before the script was ready. Both copies now load the packaged helper and wait for it before restoring text and pictures. If the helper is missing or fails to initialize, the form keeps its stored value, blocks saving and displays a message. The imported-letter cases in `scripts/rtl-letter-editor.test.js` cover all three results.

## Disease registry

D139. The registry accepts each checked diagnosis with its own coding system and code. The first Spring form could ignore these selections or fail when an unused field was absent. A clicked code takes precedence over checked boxes, then typed codes. A malformed pair stops the whole submission before any write. An unknown coding system gives a code error and other valid diagnoses can still be saved. `DxResearchControllerTest` covers the registry and Ontario billing return paths.

## Provider preferences

D140. The Tickler window accepts only requests to view or save the default assignee. Other preferences sent there could open the wrong form or change a setting before failing. The stale date window also refuses assignee requests. Neither page accepts requests for the missing old chart link form. A save sent by GET or HEAD still receives 405 with POST as the allowed method. `ProviderPreferenceRoutesUnitTest` verifies that these refusals leave the settings alone.

## Laboratory feeds

D141. A missing or unusable sender registration could terminate an upload without a reply that the sender could interpret. The feed now uses its existing exception response before copying or processing the file. Clients that request HTTP status codes receive 500 so they can retry. A registered sender with no report format uses the default parser. `LabUploadControllerUnitTest` covers both modes on the existing upload address.

## Account settings

D142. The MFA address has no standalone page. An absent or unrecognized operation once caused a server error in Spring. It again returns 404 without opening a view or changing an account. `MfaControllerUnitTest` also checks the supported operation.

## Prescription favourites and renewals

D143. A favourite or renewal sent to a page that could not display the result could start work before the request failed. Both prescription interfaces reject those combinations before copying a favourite, staging a renewal or recording a print. `RxFavoriteWriteUnitTest` and `RxRePrescribeControllerUnitTest` also check the supported operations.

## Cancelling email

D20, D25. Cancel discards only the attachments prepared in the current window. Previously an ordinary email could show an error page and an eForm could be rendered inside the redirect response. When sending is disabled, Cancel still submits the attachment key and eForm details. The window submits the cancellation once and waits for the reply before closing. The reply offers a Close button if the window remains open. An eForm returns to the saved form in a single redirect. The two `EmailSendController` test classes verify that no message is sent.

## MCEDT uploads and downloads

D144. Adding a file from the older upload list now submits it once, with the form of the mailbox. Cancel leaves the form without submitting. Choosing an operation on the wrong mailbox page could cause a server error or clear the state of an automatic download. Each operation has an address of its own now, and a page refuses a request that names one in a parameter before anything changes. `McedtOlderUploadJspIntegrationTest` and `MailboxOperationUnitTest` cover the form and the addresses.

## MCEDT file details

D145. Asking for file details without selecting a file now returns 400 before contacting the service. Returning to Update without a selection shows the saved list or an empty list. Both pages used to ask the service for details of an empty selection. `McedtResourceSelectionUnitTest` checks both pages with and without selected files.

## Immunization registry review

D87. Saving an immunization for registry review could store the dose and then show a server error. The review now accepts both new and older message dates. It still counts the fourteenth calendar day as current and reports a missing administration date before submission. `DhirReviewJspBrowserIntegrationTest` loads the review in a browser and `DhirReviewDatesUnitTest` checks the boundary.

## Counselling form

D146. When no clinician had validated the form, it posted a translation key as the clinician's name. It now posts the translated “Not validated” label in the chosen language. The name of a recorded clinician stays unchanged. `CounselingProviderJspIntegrationTest` covers the five languages and a named clinician.

## Encounter accessory save

D147. An incomplete form could erase a patient's stored encounter information before the confirmation window failed. Both the direct save and provider control refuse incomplete forms and invalid patient numbers before saving. A submitted empty field still clears that value. The chart and the saved record receive the first submitted value of each field. Extra XML fields are still stored. The popup preserves leading spaces and accented characters when returning text to the chart. `SaveDemographicAccessoryJspIntegrationTest` and `DemographicAccessoryDaoIntegrationTest` cover the two entry points and persistence.

## Patient registration

D148. Submitting a new patient without a first name, last name or sex could leave an incomplete record or cause registration to fail. The form now returns 400 before saving, identifies the missing fields and keeps the entries for correction. `DemographicAddRecordControllerSubmissionUnitTest` and `AddPatientRefusalJspIntegrationTest` cover the refusal and the form.

## eForm group names and counts

D149. A pasted blank name could create an unusable group and a long name could fail during storage. The page and the server now reject blank names and names longer than 20 Unicode code points. Names containing text keep their exact spelling and spacing. Submitting the same group again reuses its marker and extra markers no longer inflate membership counts. `AddGroupControllerUnitTest`, `EFormGroupDaoIntegrationTest`, `EFormGroupMembershipUnitTest` and `scripts/admin-panel-request-failure.test.js` cover these changes.

## Booking an appointment

D150. An incomplete appointment could reach the database and produce a server error. For a new booking a blank provider or a missing or unreadable date, start time or end time now gives 400 before saving. The same form can be corrected. Repeating a completed submission still shows the saved booking. `AppointmentAddRecordControllerSubmissionUnitTest` covers each case.

## Withdrawing SMART grants

D151. Withdrawing grants established through ONE ID could leave the grants revoked even though the audit failed and the administrator saw an error. CARLOS now commits the revocation and the SMART success audit together. A failed audit leaves the grants unchanged. `SmartAdminRevocationDaoIntegrationTest` covers success, a retry after a write conflict and rollback.

## Incoming PDF previews

D152. Previewing an incoming PDF after it had been filed or removed could show a server error. When the source is already missing, both the image preview and the extracted PDF page now return 404. A corrupt PDF still reports an error and a busy worker still advises retrying. `ManageDocumentControllerTest` covers both preview formats.

## Diagnosis quick lists

D153. Opening the editor without a valid list name or adding codes with a missing or unsupported coding system could cause a server error. The editor now returns 400 before changing the list in these cases. A valid name can still start a new list. Removing a marked code still uses its own coding system. `DxResearchQuickListInputUnitTest` covers these cases.

## Patient letter template uploads

D8. If a letter template upload stopped early, the template manager could return without a message. The page now explains why it saved nothing. Each message appears once. Template validation and deletion messages remain in place. `ErrorListPagesJspIntegrationTest` checks the populated and empty views.

## Printing chart notes

D154. A missing section flag or note selection could cause a server error. A section stays unchecked if its flag is absent. A missing selection gives 400 before PDF assembly. An explicitly empty selection still allows a printout of the selected sections. `ChartPrintReadAccessUnitTest` checks the section flags, note identifiers and missing selection.

## Searching for an allergen

D155. An unreadable allergy search could cause a server error. The search sends the search text and the categories as the fields of its form, and CARLOS returns 400 before a lookup if the search text is missing. `RxAllergyControllerUnitTest` checks both prescription screens.

## Editing an Ontario bill from an appointment

D156. The appointment form could fail to render the manual review flag and post to the wrong application. It now carries the flag and appointment number to Ontario billing in the current application. A blocked bill stays closed. `BillingEditWithApptNoJspIntegrationTest` renders all three cases.

## Adding a tickler

D157. The add page could display a server error when the manager refused a save. It now returns the standard 403 refusal page. Storage failures still return 500. `DbTicklerAddControllerUnitTest` covers both refusal types and a storage failure through the page servlet. It also checks that the storage error log identifies the exception type and location without recording the exception message.

## Rich Text Letter preventions

D158. The Preventions button could show a server error when the prevention manager refused a request. Both `/eform/rtlPreventions` and the installed `/eform/rtlPreventions.do` alias now return the standard 403 refusal page in that case. `RtlPreventionsControllerTest` checks both addresses and verifies that unrelated retrieval and output failures still return 500 when the response can be changed. It also checks that the error log identifies the exception type and location without recording the exception message.

## Reading fax accounts

D159. The fax configuration page could show a server error when the fax service denied access to the accounts. It now returns the standard 403 page for that refusal. A storage error still reaches the normal error handler. `FaxManagerImplUnitTest` covers successful reads, refusals and storage failures.

## Previewing a stored document

D160. The document picker could show a server error when the renderer refused to read a document. Both ways of requesting the document now report the same refusal before rendering. `DocumentPreviewControllerUnitTest` checks the 403 response and page. `DocumentManagerUnitTest` covers a document supplied directly.

## Report template groups

D161. Users allowed to open reports could see a server error when the service refused to read or change a template group. The service now identifies both refusals so the page returns 403. `RBTGroupManagerUnitTest` covers the separate read and write checks. `RBTGroupValidationUnitTest` distinguishes group name errors from storage failures.

## Reading chart notes by issue

D162. When the chart service refused a patient read, asking for notes by issue could show a server error in the consultation window. The service now reports the same permission refusal for all notes and active notes. `CaseManagementIssueNotesUnitTest` covers both refusals, successful reads and their audit records, and a storage failure.

## Opening the chart

D163. The chart could start displaying its panels before the header’s patient lookup was refused. The chart view and the encounter opened from it now load the requested header before reading the patient image or preparing the panels. Each path returns 403 for a refused read and redirects to the existing error page if the patient is missing. An encounter request with no patient now gets 400 before loading the image. A linked message reaches the view only after the header lookup succeeds. An unknown panel gives 400 before any panel work. `CaseManagementViewPatientIsolationUnitTest` checks those outcomes, a chart open in another window and the separate print and classic views. `CaseManagementEntryPatientIsolationUnitTest` covers the encounter entry point and the other open chart. `EncounterHeaderPatientIsolationUnitTest` checks the patient shown in the banner.

## Patient chart properties

D164. A new chart property could compare unequal to itself and disappear from a set when the database assigned its number. Chart properties now use the same identity rules as other records. The previous Java serialization version is preserved. `AbstractModelEqualityUnitTest` and `DemographicExtDaoIntegrationTest` check identity before and after saving and reloading.

## Opening the chart notes panel

D165. The notes panel could show a server error when the demographic service refused to read the patient or a consent setting. Both the chart panel and the direct `/casemgmt/ViewChartNotes` page keep the existing redirect when the selected role cannot open notes. This happens before reading the patient or recording a consent lookup. If the role permits notes but the demographic service refuses the read, both paths now show the standard 403 response. `CaseManagementViewPatientIsolationUnitTest` and `ChartNotesReadJspIntegrationTest` cover the redirect, read refusals, both patient field names and unexpected storage errors.

## Allergy search categories

D166. In both the Rx and CarlosRx allergy choosers, ticking a category could send a search with no categories selected. Browsers submit `on` for a checkbox without a value and the search recognizes only `true`. The four checkboxes of every search form now have the value `true`, so the selected brand names, generic names, ingredients or drug classes are searched. `RxAllergyControllerUnitTest` checks the categories for each box, `scripts/typed-text-request-encoding.test.js` checks the boxes.

## Saved form XML

D167. The saved-form XML writer in the release stopped the Spring build at Checkstyle because its storage switch lacked a default. A future unsupported storage type now stops the export through the existing XML write error. SQL null, empty text and empty binary values keep distinct XML elements. `CdsExportSavedFormXmlUnitTest` exercises every storage type, including these three empty values.

## The audit entry of an acknowledgement

Dnew-td-1. After a report was acknowledged, the button of the inbox and the macros looked its patient up for the audit log. If somebody had moved the report to another chart in between, the entry named the patient of that chart. Now the transaction that stores the review also reads the patient, while the report is locked, and the entry names that one. For a document, the button now takes the patient from the document's own link to the chart, as the macros did before. If the patient cannot be read, the review is not stored. `ReportAcknowledgementPatientIntegrationTest` moves the report between the two transactions, for the button and for a macro.

## Acknowledging a document after a refused comment

Dnew-td-2. On the page of a document with several pages, saving a comment put the status of the comment into the form that Acknowledge sends. If the server refused the comment, Acknowledge then sent a comment again and the document stayed in the inbox. The comment now sends its status without changing the form. `scripts/multi-page-document-comment.test.js` acknowledges after a refused comment.

## Replacing the diagnosis of an issue in a chart that is open twice

Dnew-td-3. A chart keeps the issues of the patient as they were when the note was opened. Whoever replaced a diagnosis last won: the diagnosis that another user had chosen in the meantime was lost, in the ongoing concerns as well. If both saved at the same moment, the issue and the ongoing concerns could end with different diagnoses. Two issues of the patient could also get the same one. The page now names the issue together with the diagnosis that it shows. The server locks the patient and compares it with the stored one, and the new diagnosis must not belong to the patient already. Otherwise nothing is saved, the answer is 409, and the page says why. The modern chart then loads the list of issues again, so that the next try can succeed. Deleting an issue and changing its status compare the same way. When a deletion also saves the open note, it locks the issue instead of the patient. The ongoing concerns change with the diagnosis or not at all. After a replacement the list shows the status that is stored. It used to keep the old one, and the next save of the note stored that again.

Saving a note also wrote every issue of its list back as it was when the note was opened. That brought the old diagnosis back, in the same issue or, from the classic form, as a second one, and it undid what others had changed of the status. A saved note now leaves the diagnosis of a stored issue alone and writes only the status that its own user has changed. If somebody has deleted an issue that is ticked for the note, the note keeps the diagnosis: the issue is stored again, or the one that has this diagnosis by now is linked with its own status. The form with Save did that before as well; the save before another note is opened was refused. Without a tick, or if the user may not write the issue, it is left out. The list then shows the issues as they are stored.

The classic form keeps the typed text while its user searches for another diagnosis, as it does when an issue is added. `ChartIssueTwoEditorsIntegrationTest` changes one patient's issues from two sessions, one after the other and at the same time. `CaseManagementCompactSaveTransactionIntegrationTest` saves a note whose list is out of date, from both forms, and deletes an issue with the note while it is being replaced.

## Adding issues to a chart

Dnew-td-4. When one of several ticked issues could not be saved, those before it were in the chart, but the note did not list them. Now all are saved or none, and the open note changes only after that. An issue that another user had added since the note was opened was neither listed nor ticked, and the note was saved without it. If both added it at the same moment, the patient had it twice. Now the note lists and ticks the stored issue with its own status, except that a resolved one is open again (Dnew-td-5). `ChartIssueTwoEditorsIntegrationTest` covers these cases, and `CaseManagementCompactSaveTransactionIntegrationTest` saves the note after it and finds one link.

## Assigning an issue that the chart has already

Dnew-td-5. Assigning an issue that the open note listed already set it to chronic, uncertain, not major and unresolved, and the next save of the note stored all four. Now only the last one is left: a resolved issue is open again, in the list at once and in the chart with the next save of the note. Acute, certain and major stay as they are stored. An issue that another user has added since the note was opened (Dnew-td-4) is treated in the same way. `CaseManagementCompactSaveTransactionIntegrationTest` assigns an acute, certain, major and resolved issue from both charts and saves the note with both forms.

## Opening a BC bill for adjustment

Dnew-bc-1. Adjust Bill showed a server error for every bill, wherever it was opened from: Bill Status, a remittance report, the receipt, the Teleplan simulation report or the WorkSafeBC correction page. The page looked up the invoice of the bill before it asked for the right to the patient, and the lookup refused to run without a transaction, which only a save has at that point. The lookup now starts a transaction of its own if there is none. During a save it still reads inside the transaction of the save. `BcBillingDaoTransactionIntegrationTest` opens a bill through the controller and the real DAO, and looks up invoices inside and outside a transaction.
## Pages

Dnew-page-1. The window and the dialog that forward a lab or document could not open when a favourite of the user named a provider whose record is gone. They now open without this favourite, and forwarding saves the favourites that are shown, so it is removed then. `ForwardRecipientsViewModelAssemblerUnitTest` covers it.

Dnew-page-2. The request with which the Inbox loads this choice (`/oscarMDS/ViewSelectProvider` with `X-Requested-With`) now answers with the part for the dialog alone. It used to answer with a whole page, of which the Inbox dropped everything outside the body. A request without this header still gets the window. The part goes into the dialog as CARLOS has drawn it. The Inbox used to send the answer through DOMPurify, which is for HTML that people have written.

Dnew-page-3. The SF-36 questionnaire opened without a `formId` showed a server error. It now shows a new form, as `formId=0` does. A `formId` that is no number is still an error. `FormPageViewModelAssemblerUnitTest` covers both.

Dnew-page-4. The SF-36 questionnaire has a doctype now, so the browser draws it with the usual rules. Its style sheet keeps the look; on the last of the six steps question 11 is one pixel lower. "Next page" and "Previous page" look the same and are buttons, and a screen reader says the question and the answer for each box. `StudyQuestionnairePageTest` covers the names. The names and the order of the posted fields are the same.

Dnew-page-5. A message shows no fields, buttons, labels or style sheets of its writer any more, and none of its elements has an attribute that a script of the page would obey. Text, lists, tables, links and pictures stay. The same holds in the window that writes a message and in the editor of Administration, Help/Resources Link Management. They and the patient list of the Inbox clean such HTML with `carlosPage.clean`; the patient list keeps the buttons that CARLOS has drawn in it. `scripts/carlos-page.test.js` covers it, also with the editor.

Dnew-page-6. Behind the packaged nginx a browser keeps every script and style sheet of CARLOS whose address has the `?v=` of the running build, until the next build. It used to keep those of a fixed list, and got the others again with every page. An address without this value, or with that of another build, is still not kept. `debian/assets/tests/test_nginx_front_door.py` asks for every public script and style sheet of the application.
## Measurement readings and code mappings

Dnew-chart-1. Two second names are gone, `/encounter/Measurements2` and `/encounter/oscarMeasurements/DeleteData2`. Their callers use `/encounter/Measurements` and `/encounter/oscarMeasurements/DeleteData`. After a deletion the plain name used to show a history without patient and type; it now answers as the second name did, with the history of that type or with the page that closes itself. Every deletion has to name the patient, so a reading of another patient is refused with 400 before anything is deleted; without a patient the rows used to be checked one by one. The ticked readings are deleted in one transaction: when one cannot be, all stay (`MeasurementHistoryPersisterIntegrationTest`). The first ones were gone before. A blank `historyPage` is the first page, and a history without a type answers 400 instead of an empty page. The page that closes itself after a save without script does not reload the window behind it. Therefore Enter in the date field of a new flowsheet reading saves by the script of the page, as the Save button does. `add-measurement-readonly-form.test.js` failed on the page without this. The pages that only show readings (`SetupDisplayHistory`, `SetupHistoryIndex`, `SetupMeasurements`) answer GET only; no page posted to them. `MeasurementHistoryControllerUnitTest`, `MeasurementEntryControllerUnitTest`, `FlowsheetPagesJspIntegrationTest`.

Dnew-chart-2. The pages for the mapping of laboratory codes to LOINC codes took the result to show from the address, so a link with `outcome=success` made them report a change that had not happened. They show only the result of their own request, and the pages that only open (`ViewAddMeasurementMap2`, `ViewViewMeasurementMap`) show none. Replacing a mapping without its code, name, type or new LOINC code removed the old mapping and reported success; it answers 400 and changes nothing. A GET that names a row or a new mapping showed 405; it shows the page and changes nothing. `MeasurementMapControllerUnitTest`.

Dnew-chart-3. `/oscarMeasurement/AddShortMeasurement` without a type or a value answered 200 with an empty body and stored nothing, and without patients 403. All three answer 400. `method=addMeasurements`, which no page or script sends, is gone. `FollowupMeasurementControllerUnitTest`.

Dnew-chart-4. `/encounter/GraphMeasurements` draws the readings of one or two types and answers 400 to any `method`. The medication chart and the chart of a laboratory test have the addresses `GraphMeasurementsMedications` and `GraphMeasurementsLabResults`. The charts `inclRef`, `rxincl`, `lab` and `labRef` are gone; no page linked to them. All three addresses take GET only, and a chart without a type or a test answers 400 instead of an empty picture. The rights are the same, and a locked record is refused before its name is read. `MeasurementGraphControllerUnitTest`, `MeasurementChartLoaderUnitTest`.

Dnew-chart-5. The measurement window of a form asks `/encounter/MeasurementDataByType` for the readings of a type and saves at `/encounter/MeasurementDataSave`, both by POST. `/encounter/MeasurementData` is gone, with the latest values as a script, the save of several values and the readings of a day, which nothing asked for. A request without a valid patient answers 400 instead of 403, as does a save with a type that no catalogue can hold (it was 200 with `success` false) or with an appointment that is no number (it was filed without an appointment). The refusal of a date has the reason in `errors` and no longer `invalidKeys`. An empty appointment writes no error into the log. `MeasurementDataControllerUnitTest`.

Dnew-chart-6. The editor for a clinic's own flowsheets asked one address, `/admin/Flowsheet`, for everything; its 22 operations have addresses of their own (`/admin/Flowsheet…`), reads by GET and changes by POST. The list of template names and the list without a scope, which no page used, are gone, and the answers no longer carry fields that no page reads. A request for an item says whether it is a measurement or a prevention (`kind`), so that each row of the editor opens, changes and removes its own item; Remove took both of one name before. `FlowsheetItemControllerUnitTest`, `FlowsheetRuleControllerUnitTest`, `FlowsheetItemPagesJspIntegrationTest`.
- Repaired: Remove and Edit of a prevention did nothing. Removing an item that was there twice stored an empty item. Removing a target skipped the one after it. A recommendation without a condition, a measurement type whose validation is missing and a flowsheet of a patient who is gone each broke a whole list. A measurement that was removed and added again was described twice.
- A flowsheet or an item that does not exist answers 404, and an unreadable number, a rule that cannot be evaluated or a template that cannot be copied 400, where the error page, `success` with nothing changed or a JSON text came before. The forms show their general message in both cases. Removing what is gone already is a success, as before.
- A flowsheet for one provider or one patient is refused with 400 when the form does not name them. It used to be stored and offered to nobody. A flowsheet whose scope is left at "Select Below" is refused as well, and the page asks for the scope before it sends anything. It used to be stored and offered to the whole clinic by its triggers, but stood in no list of the manager.
- A stored definition that is no flowsheet answers 400 to every operation and stands in the log. A save answered 400 before as well; showing, adding and removing ended in an error of the server.
- The column "Graphable" says yes or no; it said "true" for every item. The triggers of a flowsheet stand on lines of their own; the page showed the letters `<br/>`.
- `FlowsheetControllerUnitTest`, `FlowsheetItemControllerUnitTest`, `FlowsheetRuleControllerUnitTest`.

Dnew-chart-7. The lists of the consultation form have addresses of their own, `/encounter/ConsultationLookupServices`, `ConsultationLookupSpecialists` and `ConsultationLookupAllSpecialists`, GET only. `/encounter/ConsultationLookup2Action` is gone; without a known `method` it answered an empty 200. A request for the specialists of no service or of a number that cannot be read answers 400 instead of an empty list. `ConsultationLookupControllerUnitTest`.

Dnew-chart-8. The editor for the specialists of the consultation directory has an address for each operation: `/encounter/EditSpecialists` opens one (GET), `/encounter/AddSpecialist`, `/encounter/UpdateSpecialist` and `/encounter/DeleteSpecialists` change the directory (POST). `whichType`, `transType` and the button value `delete` are gone; a form that still sends `whichType` is refused with 400, so an open page from before an upgrade cannot add a specialist twice.
- A specialist who does not exist, or a number that cannot be read, answers 404 or 400. The general error page came before, with status 200.
- A deletion with a number that cannot be read is refused as a whole. Such a number used to be left out, and the others were deleted.
- An invalid `referral_no.pattern` in `carlos.properties` leads to the error page with an incident number. Before, every billing number was called invalid, and the number was written to the log.
- `ConsultationSpecialistControllerUnitTest`, `AddSpecialistJspIntegrationTest`.

Dnew-chart-9. The editors for the institutions and the departments of the consultation directory have an address for each operation: `/encounter/EditInstitutions` and `EditDepartments` open an entry (GET), `AddInstitution`, `UpdateInstitution`, `DeleteInstitutions`, `AddDepartment`, `UpdateDepartment` and `DeleteDepartments` change the directory (POST). `whichType`, `transType` and the button value `delete` are gone, and a request that still sends one of them is refused with 400. `/encounter/ShowAllInstitutions` answers GET only.
- An institution or a department that does not exist, or a number that cannot be read, answers 404 or 400 when it is opened or updated. The general error page came before. `ShowAllInstitutions` does the same and shows the stored name of the institution; it showed the name that stood in the address.
- A deletion with a number that cannot be read is refused as a whole. Such a number used to be left out, and the others were deleted.
- An update leaves the country of an institution as it is. The form has no field for the country, and an update used to empty it.
- The departments of an institution are replaced in one transaction that locks the institution first. Links that stay are not written again; before, every link was removed and added in a transaction of its own, an error in between lost the rest, and two administrators at the same time could store a link twice (the table has no key).
- `ConsultationInstitutionControllerUnitTest`, `InstitutionDepartmentPersisterUnitTest`, `InstitutionPagesJspIntegrationTest`.

Dnew-chart-10. The cover page for the fax of a consultation request sends to `/encounter/oscarConsultationRequest/ConsultationFormFaxQueue` and cancels at `ConsultationFormFaxCancel`. Both answer POST only. The common address `ConsultationFormFax` with `method=queue` or `method=cancel` is gone (404).
- Cancelling worked by GET as well, and a missing or unknown `method` sent the fax.
- A failure that the page does not expect leads to the general error page with an incident number. Before, the consultation request opened again with status 500.
- `ConsultationFaxSubmitControllerUnitTest`, `FaxCoverPageJspIntegrationTest`, `Batch5CharacterizationTest`.

Dnew-chart-11. Each button of the consultation request sends to an address of its own: `/encounter/RequestConsultationCreate`, `…CreateAndPrintPreview`, `…CreateAndFax`, `…Update`, `…UpdateAndPrintPreview`, `…UpdateAndFax` and `…PrintPreview`, which prints the form without saving it. All answer POST only. The field `submission` with the text of the button and the common address `/encounter/RequestConsultation` are gone (404).
- A request without `submission`, or with a text that no button has, saved nothing and still led to the page that confirms a saved request.
- `submission=And Fax`, the cover page for a stored request without saving it, had no button and is gone.
- A failure that the page does not expect leads to the general error page with an incident number. Before, the request opened again with status 500.
- An hour that is not a number, together with PM, is refused with 400 like an impossible date. Before, it ended in an error with status 500.
- `ConsultationRequestControllerUnitTest`, `ConsultationFormRequestJspIntegrationTest`, `consultation-appointment-date-only.test.js`.

Dnew-chart-12. The chart text that is copied into a consultation request or into the attachments of the BC antenatal record has an address for each kind: `/oscarConsultationRequest/consultationClinicalDataMedications`, `…LongTermMedications`, `…Allergies`, `…IssueNote` and `…RiskFactors`. They answer POST only. The common address `consultationClinicalData` with `method=fetch…` is gone (404).
- A missing or unknown `method` answered the active medications. A missing or unknown `issueType` answered an empty page with status 200; now it is refused with 400.
- A patient number that cannot be read is still a 400, now with the error page instead of an empty answer.
- `InheritedHandlerLogPrivacyUnitTest`, `ConsultationMedicationImportIntegrationTest`.

Dnew-chart-13. The attachments of an Ocean referral go to `/encounter/eReferAttach` (a new referral) and `/encounter/eReferEdit` (a stored one). `/encounter/eRefer` with `method` is gone (404); without a known method it answered an empty page with status 200 and did nothing. The function `eRefer` of the page, which the toolbar of Ocean calls, keeps its name.
- `OceanEReferralAndNoteManagerCleanRoomUnitTest`, `OceanEReferralAttachmentEditIntegrationTest`, `chartspace-ocean.test.js`.

Dnew-chart-14. A window that comes back from ONE ID on its way to eConsult is sent to `/econsultContinue`, which names the patient before eConsult opens. It was `/econsult?resumed=1`, which is refused with 400 now. `/econsult` answers GET only; it answered POST as well.
- `EConsultPatientContextMessageUnitTest`, `ContextualLaunchPatientContextUnitTest`, `econsult-resume.test.js`.

Dnew-chart-15. The guideline page answers 400 for a missing or unreadable guideline and an unreadable patient, and 404 for an unknown guideline or patient. It answered 200 with one English sentence, or 500. The published address `guidelineAction` takes `method=list` and `method=detail` by GET and nothing else; without a method it listed the guidelines.
- `DSGuidelineControllerUnitTest`.

Dnew-chart-16. The popup of the patient photo saves to `/ClientImageSave` and clears at `/ClientImageDelete`. The common address `/ClientImage` with `method` is gone (404); without a known `method` it saved the file. The right for the patient is checked before the file: whoever may not change the patient gets 403 also with a file of a wrong kind, which was 400.
- `ClientImageControllerTest`, `ClientImageUploadJspIntegrationTest`.

Dnew-chart-17. `/encounter/IncomingEncounter` answers GET only. A provider number or an appointment number that cannot be read, and a value of more than 255 characters, are answered with 400; it was the general error page with status 200. Three branches that no page reaches are gone: `PEAttach=yes` copied a note into the chart of another patient for the popup of the program module that #7238 removed, `demographicSearch` and `splitchart` belonged to pages that are gone. Opening a chart no longer loads the allergies, the prescriptions and the older encounter text, which no page shows.
- `IncomingEncounterRequestIsolationUnitTest`, `IncomingEncounterAppointmentOwnershipIntegrationTest`.

Dnew-chart-18. The Exit button of the retired encounter editor replaces the sizes of the provider's windows in one step. It deleted them first and stored the new ones after that, so an error between the two lost them.
- `EncounterLayoutPersisterIntegrationTest`, `EctSaveEncounterPatientIsolationUnitTest`.

Dnew-chart-19. The groups of measurements: each button has an address of its own; the common addresses `SelectMeasurementGroup`, `EditMeasurementGroup` and `MeasurementGroupDecisionSupport` are gone (404). Pages that only show something answer GET only. A name that no group can have is answered with 400; it was 403. After a new name, an added or a removed type and a deleted group the browser is redirected to the next page, where it got the page itself or a page that sent itself on by a script. The group stands in the form and no longer in the session, so two windows with different groups do not change each other's group. `ViewProcessAddMeasurementGroupAction`, which no page used, is gone. "Cancel" on the page that removes a decision support sends nothing; in a window that a script may not close it removed the decision support.
- `MeasurementGroupControllerUnitTest`, `MeasurementGroupPersisterIntegrationTest`, `MeasurementGroupPagesJspIntegrationTest`.

Dnew-chart-20. The immunization schedule of a patient and the immunization sets of the clinic: each button has an address of its own; `initSchedule`, which was a second name of `loadSchedule`, and `deleteSchedule` are gone (404). `saveSchedule` with `hdnAction` and `deleteImmunizationSet` with `operation` get 400. Pages that only show something answer GET only. After a change the browser is redirected to the schedule or to the list, where it got the page itself; reloading it added the sets to the schedule or stored the new set a second time. An unknown set of the clinic is answered with 404 and a number that cannot be read with 400; both were 500. A new set whose fields have gaps is stored up to the first gap; it was 500.
- `ImmunizationScheduleControllerUnitTest`, `ImmunizationSchedulePersisterUnitTest`, `ImmunizationPersistersIntegrationTest`, `ImmunizationSchedulePagesJspIntegrationTest`, `ImmunizationSetControllerUnitTest`, `ImmunizationSetGridUnitTest`, `ImmunizationSetPagesJspIntegrationTest`.

Dnew-chart-21. ChartSpace: the header fields that a layout adds, several boxes in one request and the two lists of the layout editor have an address each (`chartspaceHeaderItems`, `chartspace/blocks`, `chartspace/widgetOptionsMeasurements`, `chartspace/widgetOptionsEforms`); `chartspace` with `headerItems` and `chartspace/block` with `ids` get 400, `chartspace/widgetOptions` is gone (404). The layout is saved, set to a preset and reset at `chartspace/layoutSave`, `layoutPreset` and `layoutReset`, the one of the clinic at `layoutClinicSave` and `layoutClinicReset`, and checked at `layoutCheck`; `chartspace/layout` with `method` and `scope` is gone, so an editor that was open during an upgrade has to be loaded again before it can save. A request that names two patients is answered with 400; the first one counted. A program of the chart that is not the provider's own is refused with the page for missing rights; it was a bare 403.
- `ViewChartSpaceControllerUnitTest`, `ChartSpaceBlockControllerUnitTest`, `ChartSpaceWidgetOptionsControllerUnitTest`, `ChartSpaceRequestValidatorUnitTest`.

Dnew-chart-22. The boxes in the columns of a chart (`/encounter/display…`) know no `json=true` any more: the parameter is ignored and the answer is the box. No page or script sent it. A request without a usable patient or with an unreadable appointment is still answered with 400, without the English sentence of the program in it. The log names types and code locations of a failure, not its text.
- `EctDisplayRequestIsolationUnitTest`, `EncounterPanelPrivilegeRegressionUnitTest`.

Dnew-chart-23. The chart (`/CaseManagementView`): what a request asks for has an address of its own (`CaseManagementViewNotesPage`, `…Note`, `…ListNotes`, `…ListNotesBatch`, `…Search`, `…AddToDiseaseRegistry`, `…ClientHistorySave`, `…ClientHistoryPrintPreview`). The old values of `method` for these get 400; `CaseManagementView` itself shows the chart whatever other value `method` has, because the save of a note sends the browser on to it. A page of notes, the text of one note and a search answer POST only, as the chart asks for them. The form of the client history sends `socialHistory`, not `cpp.socialHistory`; its row is written in one transaction. A provider number that is no provider number is answered with 400 for one box too, as it was for several; it was 500 there. Gone, because no page led to them: `save`, `saveAndExit`, `viewNotes`, the list of a box as JSON (`json=true`), the buttons “Unlock” of the older chart, whose address showed the chart again and unlocked nothing. The issue lists of ChartSpace always leave out current history, diagnostic notes and past ocular history, as the lists of the chart do; which of the 13 codes they knew depended on which page had been opened since the start of the server. The log names types and code locations of a failure, not its text.
- `CaseManagementViewPatientIsolationUnitTest`, `CaseManagementViewNoteAccessUnitTest`, `CaseManagementViewFilterUnitTest`, `CaseManagementViewBatchNotesUnitTest`, `ClientHistoryPersisterIntegrationTest`, `CppUtilsUnitTest`.

Dnew-chart-24. Saving an item of a history box whose list address carries `issue_code` without a value (`issue_code=`) is answered with 400 and nothing is stored. It ended in an error of the server.
- `CaseManagementNoteRevisionConflictUnitTest`.

Dnew-chart-25. The pages of the measurement groups show names of groups, types, style sheets and decision supports as text. A name with a quotation mark or `<` ended the field or the list there, and the button then sent a cut name. Adding a type that the group already has changes nothing, and removing a type removes it also when it is stored twice; both came from older saves and could not be repaired on the page.
- `MeasurementGroupPagesJspIntegrationTest`, `MeasurementGroupPersisterIntegrationTest`.

Dnew-chart-26. A line break in the heading of a column of an immunization set is shown as a line break again, in the schedule of a patient and in the set of the clinic. The pages showed the letters `<br>`.
- `ImmunizationSchedulePagesJspIntegrationTest`, `ImmunizationSetPagesJspIntegrationTest`.

Dnew-chart-27. Two people who change the same flowsheet at the same moment both keep their change. The second one stored the definition that had been read before the first one was done, and the first change was lost. A definition without a heading, as an uploaded one can be, no longer stops the editor: the list of its items is empty, and the first item that is added brings the heading.
- `FlowsheetDefinitionServiceIntegrationTest`, `FlowsheetItemControllerUnitTest`.

Dnew-chart-28. The role of a professional contact travels as a value in the address that the Contacts box of the chart opens. A role with an apostrophe or `&` ended the script or the value, and the window did not open or showed a cut role. A contact of an unknown kind has no link; it had the link of the contact above it.
- `EctDisplayContactsPhoneUnitTest`.

Dnew-chart-29. The links to a guideline in the summary of a patient (REST) end after the number of the patient. They ended with a leftover of a script, `&parentAjaxId='); return false;`.
- `DecisionSupportSummaryUnitTest`.

Dnew-chart-30. The list of progress notes of the classic chart: "Program" sorts by the program and "Role" by the role. "Program" sorted by the role and "Role" did nothing. On its Search tab the words Summary and Detailed and the choice of the order work: the button of the form had the name `submit`, which hid the function that they call. A search that names only the patient finds all notes; it ended in an error of the server.
- `CaseManagementViewFilterUnitTest`.

Dnew-chart-31. The consultation directory. A second click on "Add", or a reload of the page that confirms it, no longer adds a specialist, an institution or a department a second time: the page names the stored entry again. The button that deletes departments says "Delete Department"; it said "Delete Specialist". The log has a line for each deleted department, as for institutions and specialists. The specialists of a service are replaced in one transaction: a number that is not readable is answered with 400 and leaves them as they are, where the first part of the change was stored before. A service that does not exist answers 404. `/encounter/ShowAllServices` takes only GET, as every link uses it, and its links no longer carry the name of the service.
- `ConsultationServiceControllerUnitTest`, `ConsultationInstitutionControllerUnitTest`, `ConsultationSpecialistControllerUnitTest`, `ConsultationDirectoryPersisterIntegrationTest`, `InstitutionPagesJspIntegrationTest`.

Dnew-chart-32. The window that chooses the patients of a group note shows the error page when it is refused. It was an empty window. The status is the same: 400 for a number that names nothing, 403 without the right to write in the chart or in the chart of a recipient, 409 when the editor has gone on to another note. `GroupNoteSelectControllerUnitTest`.

Dnew-chart-33. Printing the whole chart sends nothing before the PDF is complete and its line is in the log. A print that fails, or one that cannot be logged, shows the error page. The browser was given a broken download before. A note whose issue is missing in the list of issues no longer stops the print, and an unknown patient is answered with 404. (`ChartPrintReadAccessUnitTest`)

Dnew-chart-34. Closing a note without a change showed the image that folds it twice, both with the same id. It is there once. `echart-note-save-order.test.js` closes one. The print of the notes of a range of dates takes an open note whose date is entered without a time; it left such a note out. release/2026.08 has the same fault.

Dnew-chart-35. The question whether the patient agrees to students (setting STUDENT_PARTICIPATION_CONSENT) behaves like the one about informed consent, whose record it writes. Cancel left the box ticked. After a lost answer the box could be used again, which stored the consent a second time; now it stays closed until the chart is opened again, and a message says so. `chart-informed-consent.test.js`. release/2026.08 has the same faults.

## Following a request

Dnew-ftrace-1. Each failure had a random incident number, which stood in one line of the log. The replaced error pages of `ResponseSanitizationFilter`, the mobile and SMART answers with `X-Correlation-ID`, the refused clinical report, the e-mail windows and the page that saves preferences made up numbers of their own. Now a request has one number, made by `RequestNumberListener`. It is the incident number, the reference and the correlation ID of all these answers, and stands as ` [request …]` at the end of the first line of each log event, in `csrf.log` and `waf.log` too. An error page that the container shows, for an exception in an included JSP or after `sendError`, for example for an unknown address, has the number as well; it had none. The scripts that read the log (`server-log.js`, `installed-fault-events.js`, `lab-fault-log-records.js`, `deb-server-log-audit.sh`) take the number off before they compare. The new file `requests.log` has the count and times of each declared address, HTTP method and class of answers for every hour; seven older files are kept. `RequestTracingTomcatIntegrationTest`, `LogLineUnitTest`, `RequestTimingsUnitTest`, `ErrorPageLoggerUnitTest`, `EmailComposeControllerUnitTest`, `ManageEmailsControllerResendUnitTest` and `ProviderUpdatePreferenceJspIntegrationTest` cover this.
Dnew-chart-36. The list of consultation requests says when a date was not readable and does not limit it. It opened without the limit and said nothing, and what had been typed went into the log. The other date still counts. `ConsultationControllerUnitTest`. An `offset` or `limit` that is not a number no longer refuses the page, which then begins at the first request.

Dnew-chart-37. Types of measurements (Administration, Customize Measurements). After Delete the browser is at the address of the list, so reloading the page deletes nothing again and asks nothing. A number of a type that cannot be read is answered with 400; it was 500. The form for a new type is shown with its rules after each answer, also when its address is called directly. The confirmation above the forms stands in a list like all other messages. `MeasurementTypeControllerUnitTest`, `MeasurementTypePagesJspIntegrationTest`.

Dnew-chart-38. Deleting one of several measuring instructions of a type leaves the type in its groups. It was taken out of all groups with the first instruction, although the type was still there, so the entry page of a group lost its field. It goes with the last one. `MeasurementTypePersisterIntegrationTest`. release/2026.08 has the same fault.

Dnew-chart-39. A measuring instruction that has just been added is used by the charts at once, as a new type is. Where a flowsheet asks for a type, it shows the newest instruction of the type with the rule for the values, and takes both from a list in memory. Nobody renewed that list after this change, so the page went on with the instruction and the rule of before until some other change of the types or a restart. `MeasurementTypeControllerUnitTest`. release/2026.08 has the same fault.

Dnew-chart-40. Style sheets of the groups of measurements (Administration, Customize Measurements). After Delete the browser is at the address of the list, and after a change of the style sheet of a group at the address of the groups, so reloading the page sends nothing again. OK on the page of a group while the clinic has no style sheet yet goes back to the groups; it was an error page. A number that cannot be read is answered with 400 and changes nothing. Such a number of a style sheet to delete was taken for 0, which removed every group without a style sheet from the list of groups; the page itself never sends one. The choice for a group was answered with 500, a name that no group can have with 403. An empty file is answered with 400 and the form. A name whose file cannot be written is not stored either, and a file is deleted only when its name is. The confirmation above the form stands in a list like all other messages. The lists of the types and of the style sheets, their forms and the list of the groups answer GET only; nothing sent a POST there. `MeasurementStyleSheetControllerUnitTest`, `MeasurementStyleSheetPersisterIntegrationTest`, `MeasurementStyleSheetPagesJspIntegrationTest`.

Dnew-chart-41. Administration report on the installed forms: the CSV file has an address of its own, `/form/nativeHandlersExport`, with the same rights and the same choice of lines. `format=csv` at the address of the page is answered with 400; the link on the page was its only sender, so only a page that was open during the upgrade has to be loaded again. `AvailabilityPageUnitTest`, `NativeFormListsJspIntegrationTest`.

Dnew-chart-42. Administration, Select Forms: hiding a form that is hidden already changes nothing. Every shown form lost one place, so the first form disappeared from the menu of the chart too. The panel of a second administrator, or one that had been open for a while, still offers such a form. `SelectFormsSharedOrderUnitTest`. release/2026.08 has the same fault.

Dnew-chart-43. Administration, Select Forms. Add, Delete, Move Up and Move Down have an address each: `/form/ShowForms`, `/form/HideForms`, `/form/MoveFormsUp`, `/form/MoveFormsDown`. `/form/select` answers nothing any more, and `/form/setupSelect`, the panel, answers GET only; only the panel itself sent there. All that a button changes is stored together or not at all, and two administrators who press at the same time change the list one after the other. The panel works on a page of its own as well, where its buttons did nothing. A form whose name has a comma stays selected after a move. `SelectFormsPanelIntegrationTest`, `EncounterFormMenuPersisterIntegrationTest`.

Dnew-chart-44. RH immune globulin. A form or a change that names a pregnancy which somebody has closed meanwhile is refused like any other pregnancy that is not open; it was opened again. The answers, their texts and the entries in the log of the clinic are the same. `RhImmuneGlobulinControllerUnitTest`, `RhImmuneGlobulinPersisterIntegrationTest`.

Dnew-chart-45. Administration, Import Form Data. A file that is no ZIP archive shows the message that the archive could not be imported and the form; it was an error page. The form answers GET only. `FrmXmlUploadControllerSecurityUnitTest`.

Dnew-chart-46. The Vascular Tracker and the other forms with a list of measurements find that list also when CARLOS runs from the packed WAR. A stored record that cannot be read gives the error page with an incident number, which the log has as well; the log had nothing. `FrmFormPatientIsolationUnitTest`.

Dnew-chart-47. `/form/forwardshortcutname`, which opens a form by its name, answers GET only. All links to it are links. `FormForwardControllerUnitTest`.

Dnew-chart-48. Dashboards: the export of the rows behind an indicator answers POST only, as the page sends it, and its file is always called `indicator_data-` and the time; no page sent another name for it. `ExportResultsControllerUnitTest`.

## Test fixtures

- During a package upgrade the DrugRef check now recognises the Rx link in Patient Search on beta10 and the Rx button on the current release. Looking only for a button made the check report missing prescribing access before the upgrade could start. `drugref-ui-state.test.js` covers both controls and refuses a chart with only an encounter link.
- The Excelleris ownership test sets its temporary directory to 0750 explicitly. With a 0077 umask the fixture used to start at 0700, so the test could not tell whether the client had changed its permissions. The client and upload protocol are unchanged.
- The test route table keeps the full dispatch target for each outcome. When assembling the test web application, outcomes such as `setTicklerPreferences.jsp?error` refer to the same file as the plain JSP. The server used to look for a second file with a question mark in its name.
- Test data generation uses Java reflection to leave static fields alone. Removing the validation and Struts dependencies also removed the transitive Javassist class that the test helper imported. `EntityDataGeneratorUnitTest` checks both the generated instance field and the shared default.
- The prevention chart fixture runs the manager’s real `getHiddenItems()` method. A mock of the interface returned an empty set without reading the clinic setting. The test checks one bulk lookup and one setting read for several doses.
- The servlet inventory now matches the DejaVu files shipped after release change #7708. It removes the 12 deleted packaging files. The 22 font files, AUTHORS and LICENSE remain. `WebXmlServletMappingUnitTest` still checks the exact list of files the application does not serve.
- The shared CDS test group now includes `Cds4SigInterpretationUnitTest` from #7773. The inventory check caught its omission before the class could be left out of the native test run. It now checks seven prescription directions, including conflicting product names.
- The release audit now counts the Ontario training files that the Debian package ships after #7793. It had missed the generator, supporting scripts, guides and license. The audit includes the PDF verification manifest `requirements-audit.txt` added in #7844. `ScopeInventoryTest` checks the file patterns and manifests in `stage-demo` while keeping unrelated test files out of the release inventory.
- The BC invoice and accounts receivable PDF checks accept the currency sign used by Java when the locale has no country (#7869). The regression checks both reports and rejects a balance with the wrong sign.
- The release inventory and CDS test selection now include the product catalogue generator added by #7857. A change to that file alone previously missed both checks. The selector and release scope tests cover the generator.
- The DrugRef deployment check takes MariaDB from the final stage of the development database Dockerfile. After #7793 it selected the Debian training stage and could not load the schema. `DatabaseSettingsTest` checks the two-stage build and rejects a non-MariaDB final stage.
- The browser fixture contract now checks the release versions of the chart drawing and inbox pagination tests. The previous hashes rejected both scripts before the fixtures could run. Chromium recorded 1,805 and 57 assertions respectively, raising the combined minimum by 31. The existing fixture contract test verifies every script digest.
- The browser fixture contract includes the chart template placement check added by #7805. Its 38 assertions cover placement, undo, cancellation and stale responses. The 30 fixtures now require at least 11,643 assertions.

## Coverage

- JaCoCo 0.8.16 could not instrument `DemographicExportController` because the export method exceeded the bytecode writer's operation limit. Extracting the appointment section restores coverage. The export format is unchanged. `DemographicExportControllerPatientOutcomeUnitTest` checks that two synthetic charts retain their own appointments, including the duration, notes, reason and provider.
