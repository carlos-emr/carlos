# Servlets that are controllers now: pictures, QR code, printed forms and prescriptions

Form of `differences.md`. "Before" is release/2026.08. The addresses and who may use them are the same; the bytes of the pictures, PDFs, fax files and texts were compared with the old classes before those were deleted.

- servlets-1 Pictures (`/imageRenderingServlet`, `ImageController`).
  - No `source`, or one that does not exist: before 500, now 400. No page of CARLOS sends such a request.
  - A patient photo or a drawn signature that cannot be read because of a fault (database, file): before 404 and a picture frame without a picture, now 500 with an incident number in the log. The picture frame looks the same.
  Tests: `ImageControllerUnitTest`, `ImagePatientAccessUnitTest`, `ImageStoredSignatureAccessUnitTest`.
- servlets-2 QR code of a prescription (`/contentRenderingServlet/...`, `RxPrescriptionQrController`). Without the right to see prescriptions at all: before a bare 403, now the refusal page with 403. Tests: `RxPrescriptionQrControllerUnitTest`.
- servlets-3 Printing the original forms (`/form/createpdf`, `FormPrintController`): the same explanation with 422. Tests: `FormPrintControllerUnitTest`.
- servlets-4 Printed and faxed prescriptions (`/form/createcustomedpdf`, `/carlosrx/createcustomedpdf`, `RxPrescriptionPdfController`).
  - Without the right to see prescriptions at all: before a refusal with its own sentence, now the refusal page of every other address, with 403. A request whose session ends in between gets 403 as well, before 401.
  - Only GET, HEAD and POST are answered; before every method printed. A fax still needs POST and gets 405 otherwise.
  Tests: `RxPrescriptionPdfControllerUnitTest`, `RxPrescriptionPdfClinicUnitTest`.
- servlets-5 Printing a prescription for a user without stored preferences (`PrescriptionQrCodeUIBean`): before an empty row of preferences was stored on the way, now nothing is. The print is the same. The preference page still stores the row.

## Addresses that go

| Address | Instead | Why nobody misses it |
|---|---|---|
| `/servlet/OscarDownload` | `/billing/CA/ON/OhipFileDownload`, `/billing/CA/BC/DownloadBilling`, `/oscarReport/ObecDownload` | The pages that list the files use these addresses. No other caller in CARLOS, the form packages or the other repositories |
| `/servlet/io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil.ScatterPlotChartServlet` | `/encounter/GraphMeasurements` | No page, script or eForm that was searched asks for it |

The session value `homepath`, which two pages set for the first of them, is gone too.
