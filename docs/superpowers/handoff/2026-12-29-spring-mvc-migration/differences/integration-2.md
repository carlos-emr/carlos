# Register: the open classes of integration (laboratory reports, inbox windows, fax recipients)

Form of `differences.md`. "Before" is the page with its older controller; its words and layout stay the same.

## Pages of a laboratory report and of the values of a patient

- Dnew-integration-2-1 Pages that only show something answer GET (and HEAD): `/lab/CA/ALL/ViewLabDisplay`, `/lab/ViewDemographicLab`, `/lab/CA/ON/ViewLabValues`, `/lab/CA/ON/ViewLabValuesGraph`,
  `/lab/ViewCumulativeLabValues`, `/lab/ViewCumulativeLabValues3`, `/oscarMDS/ViewCreateLab`, `/oscarMDS/ViewCreateLabTest`, `/oscarMDS/ViewSearch`, `/oscarMDS/ViewSelectProviderAltView`, `/oscarMDS/ViewSplit`,
  `/oscarMDS/SearchPatient`, `/oscarMDS/ViewOpenEChart`. A POST is answered with 405; before, it showed the page. Links, `window.open` and redirects lead to them, nothing posts to them. These still answer both: the
  four pages of a report that the Inbox includes with the method of its own request, one row of the cumulative values, both PathNet searches, the search for the patient of a report, and the printing.
  Test: the table of the addresses (`PageRouteTableUnitTest`). Recordings: only a phase that posts to every address.
- Dnew-integration-2-2 A request without a readable number of a report, a document or a patient gets 400 with the error page. Before, it was 400 with an empty window (reports, values, the list of a patient's reports, the search for
  the patient, the printing, the split view), and 500 for the two cumulative pages `/lab/ViewCumulativeLabValues` and `/lab/ViewDisplayLabValue`. A stored document that is closed to the user is answered by `/oscarMDS/ViewSplit` with the
  page for a missing right; before, 403 with an empty window. Tests: `LabDisplayControllerUnitTest`, `LabValuesControllerUnitTest`, `InboxReportControllerUnitTest`, `LabPatientSearchUnitTest`.

## Print of a laboratory report (`/lab/CA/ALL/PrintPDF`)

- Dnew-integration-2-3 A report that cannot be printed.
  - What was wrong: the headers of the file went out before the file was made. When the printing failed (a document inside the report was broken, for example), the user got a file `…_LabReport.pdf` that held the
    HTML page of the report, and no program could open it. Nothing said that the printing had failed.
  - What is right now: the file is made and checked first, then sent whole. A failure is the error page with its number. A number without a report is 404.
  - The answer with a PDF has also `Content-Length`, `Pragma: no-cache` and `Expires`, as every other report of CARLOS.
  - Tests: `LabPrintoutComposerUnitTest`, `LabDisplayControllerUnitTest.shouldShowTheErrorPage_whenTheReportCannotBePrinted`.

## Patient of a laboratory report

- Dnew-integration-2-4 The way from a report to its patient (`/oscarMDS/SearchPatient`). A report number that is not a number is 400; before, the search opened with that text and answered 400 itself. When the database
  cannot be read, the user gets the error page; before, the search opened as if the report belonged to nobody, so a user could file it a second time. A space in the address of the redirect is `+`, before `%20`; the
  search reads the same name. Test: `LabPatientControllerUnitTest`.
- Dnew-integration-2-5 Filing a report under a patient, and taking it out of the chart (`/oscarMDS/PatientMatch`, `/lab/CA/ALL/UnlinkDemographic`). The statuses stay (200, 302, 400, 403, 409, 500), and the scripts of the pages read only
  them. A 403 has the page for a missing right and a 500 the number of the incident in it; the log names the number instead of "Lab … could not be unlinked". The JSON answer of `PatientMatch` names its character set.
  Tests: `LabPatientControllerUnitTest`, `LabPatientUnlinkUnitTest`.
- Dnew-integration-2-6 "Send to MRP" (`/oscarMDS/SendMRP`): when the database does not confirm the change, the log has the types and the places of the exceptions, not their texts, which can name a report. The status is 500 as before.
  Test: `MrpDeliveryServiceUnitTest.shouldAnswerServerError_whenTheRoutingCommitIsNotConfirmed`.

## Macros, filing for colleagues, fax recipients

- Dnew-integration-2-7 A macro that files a tickler for a report (`/oscarMDS/RunMacro`).
  - What was wrong: the tickler was stored first and the report attached to it afterwards. When that failed, a tickler stayed that did not say which report it was about. The provider saw an error, ran the macro again and
    had a second tickler.
  - What is right now: both are stored together or not at all.
  - A macro without a name in the preferences is passed over; before, it stopped every macro of the provider with an error. A failed audit is logged with the places of the exceptions, and the texts of the log lines are new.
  - Tests: `TicklerWithAttachmentIntegrationTest`, `TicklerAttachmentServiceUnitTest`, `LabMacroServiceUnitTest`.
- Dnew-integration-2-8 Filing a report for colleagues (`/oscarMDS/FileLabsOnBehalf`). Another method than POST gets the page for a wrong method, with the status 405 as before; it was a line of JSON. The script of the page only
  posts. A failure is logged with the types and the places of the exceptions. Test: `FileLabsForColleaguesUnitTest`.
- Dnew-integration-2-9 The search for fax recipients (`/fax/SearchFaxRecipient`) logs a failure of the database with the types and the places of the exceptions. Answers stay the same. Test: `FaxRecipientSearchControllerUnitTest`.

## Files with laboratory reports from outside (`/lab/newLabUpload`, `/lab/CMLlabUpload`, `/lab/labUpload`)

- Dnew-integration-2-10 The file is taken from the field `importFile`. Before, the first file of the form was taken, whatever its field was called. `importFile` is the name that OSCAR 19 asks for and that
  `docs/excelleris-pull.md` states, so programs that worked with OSCAR 19 send it. A file in another field is answered like a missing one. Everything else that a program sends or reads stays: the
  addresses, `service`, `key`, `signature`, `use_http_response_code`, the XML answers, their words and the statuses. A GET stores nothing, as before.
  - The file of a signed report has another generated middle part in its name (`LabUpload.LabUploadVerify….tmp.<time>`). Nothing reads that name.
  - Tests: `LabUploadAddressesUnitTest`, `SignedLabImportServiceUnitTest`, `SignedLabFeedUnitTest`, `CmlLabImportServiceUnitTest`, `PathNetLabImportServiceUnitTest`.
