# eform: library of the eForms, eForms of a patient, form pages

Form of `differences.md`. "Before" is the Struts version unless something else is said. Classes are named without `Controller`; pages lie below `src/main/webapp/WEB-INF/jsp`.

- eform-1 Upload of an eForm (`EFormLibrary.upload`, page `eform/partials/upload.jsp`). The subject is stored; it was read under a name that the page does not send (DEF-098). A refusal shows its reason and keeps the fields.
  Tests: `EFormLibraryControllerUnitTest`, `EFormLibraryIntegrationTest`. Recordings: the page after a refused upload.
- eform-2 Editor of the library (`EFormEditor`). A form that is no longer stored gives the message `eform.errors.form_gone` instead of the failure page. A number `fid` that cannot be read answers 400; no page sends one.
- eform-3 Export and import have addresses of their own: `GET /eform/exportEForm?fid=` (`_eform` r) and `POST /eform/importEForm` (`_admin.eform` w or `_admin` w). `/eform/manageEForm` is gone; it is not in `tables/frozen.tsv`.
  An import without a file says "No file was selected", and an archive whose description cannot be read says so. The forms of one archive are stored completely or not at all, as before; so does the archive of form records.
- eform-4 Groups (`EFormGroup`). A removal without a readable form or without a group is refused with 400. Before, `fid=0` or an unreadable number removed the marker that keeps an empty group in the list.
- eform-5 Delete and restore a form of the library. An unreadable `fid` shows the general page for 400 instead of the text "Missing or invalid fid". The status is the same.
- eform-6 A new eForm is stored as stable (`eform.stable` = 1, the default of the column). Before, every form that CARLOS stored was marked as unstable from the start, so the mark that a failing script sets said nothing. No page shows the mark yet.
- eform-7 Every change of the library and of its groups is one transaction.

## Addresses that go

| address | what it did | used by | instead | risk |
|---|---|---|---|---|
| `/eform/manageEForm` | exported (`method=exportEForm`) or imported (`method=importEForm`) forms | `efmformmanager.jsp`, `partials/import.jsp` | `/eform/exportEForm`, `/eform/importEForm` | none known: it is not in `tables/frozen.tsv` |
