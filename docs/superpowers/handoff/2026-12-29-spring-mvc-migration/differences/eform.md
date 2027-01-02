# eform: library of the eForms, eForms of a patient, form pages

Form of `differences.md`. "Before" is the Struts version unless something else is said. Classes are named without `Controller`; pages lie below `src/main/webapp/WEB-INF/jsp`.

- eform-1 Upload of an eForm (`EFormLibrary.upload`, page `eform/partials/upload.jsp`). The subject is stored; it was read under a name that the page does not send (DEF-098). A refusal shows its reason; the fields are empty again, as before.
  Tests: `EFormLibraryControllerUnitTest`, `EFormLibraryIntegrationTest`. Recordings: the page after a refused upload.
- eform-2 Editor of the library (`EFormEditor`). A form that is no longer stored gives the message `eform.errors.form_gone` instead of the failure page. A number `fid` that cannot be read answers 400; no page sends one.
- eform-3 Export and import have addresses of their own: `GET /eform/exportEForm?fid=` (`_eform` r) and `POST /eform/importEForm` (`_admin.eform` w or `_admin` w). `/eform/manageEForm` is gone; it is not in `tables/frozen.tsv`.
  An import without a file says "No file was selected", and an archive whose description cannot be read says so. The forms of one archive are stored completely or not at all, as before; so does the archive of form records.
- eform-4 Groups (`EFormGroup`). A removal without a readable form or without a group is refused with 400. Before, an unreadable number removed the marker that keeps an empty group in the list.
- eform-5 Delete and restore a form of the library. An unreadable `fid` shows the general page for 400 instead of the text "Missing or invalid fid". The status is the same.
- eform-6 A new eForm is stored as stable (`eform.stable` = 1, the default of the column). Before, every form that CARLOS stored was marked as unstable from the start, so the mark that a failing script sets said nothing. No page shows the mark yet.
- eform-7 Every change of the library and of its groups is one transaction.
- eform-8 Field notes (`FieldNote`): each operation has an address of its own, and `method` is gone. Selecting and unselecting forms and writing the list down are one transaction. The Word file gets its name through the common header, so a name with special characters arrives whole; a resident without a name gives `report.doc`.
  Tests: `FieldNoteControllerUnitTest`, `FieldNoteServiceIntegrationTest`.
- eform-9 Remove and restore a form of a patient (`PatientEForm`). 400 and 409 show the general page instead of a line of text; the status is the same. The way back keeps the list, its order and the appointment as before.
- eform-10 Pages of a patient (`EFormDisplay`, `EFormList`). A new form without a readable patient answers 400; it was 500. A wrong number of a stored form answers 400.
- eform-11 Attachments of a letter (`EFormAttachment`). The selection is replaced as a whole or not at all. Refusals show the general page; the text for ambiguous laboratory reports stays (409).
- eform-12 `/eform/efmPrintPDF`: `submit=printAll` and every other unknown value answer 400. The branch for `printAll` goes: its redirect lost the values that the graph needs, and nobody calls it.
- eform-13 Saving a form (`AddEForm`). A refusal before the form is stored answers with its text and 400, 403, 409 or 500. Before, some of them showed the page of a stored form with the words "No Such Form in Database" (DEF-097).
  What the template of a form writes into the chart (notes, documents, preventions, messages, ticklers, consultations) is one transaction: all of it or nothing. The text of 409 that names the missing step stays.
  Tests: `AddEFormController…UnitTest`, `EFormSubmissionServiceIntegrationTest`.
- eform-14 The PDF of a preview or a download is deleted from the temporary directory in every case. Before, it stayed after every download and preview that followed a save.
- eform-15 The two addresses that continue with an incomplete PDF (`ApprovedEFormPdf`) show the general page for 400, 403 and 404 instead of a line of text.

## Addresses that go

| address | what it did | used by | instead | risk |
|---|---|---|---|---|
| `/eform/manageEForm` | exported (`method=exportEForm`) or imported (`method=importEForm`) forms | `efmformmanager.jsp`, `partials/import.jsp` | `/eform/exportEForm`, `/eform/importEForm` | none known: it is not in `tables/frozen.tsv` |
| `/eform/fieldNoteReport/fieldnotereportdetail?method=download` | the field notes of a resident as a Word file | `fieldnotereportdetail.jsp` | `/eform/fieldNoteReport/DownloadFieldNoteReport` | none known |
| `/eform/eFormAttachmentForm` | nothing: it always answered 501 | nobody | none | none |
