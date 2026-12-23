# Rx: The PDF of a prescription leaves out the clinic's province and fax number, and a printed PDF carries the fax line

> **Draft, not filed.** Priority: medium. For: `carlos-emr/carlos`. Group: [repair 9](README.md#repair-9). Text checked by a second reader.

## What happens
The prescription exists twice in the program: once as the page for "Print" and once as the PDF for the fax and the Rx logo. The two do not show the same. The clinic's province is on paper only. The PDF from the Rx logo also leaves out the clinic's fax number. The line "This fax contains confidential patient information ..." also stands on a PDF that is only printed. The pharmacy gets an incomplete clinic address.

## Steps to reproduce
1. Open Rx for a FAKE patient, prescribe a drug and press "Save And Print".
2. Compare the prescription in the window with the PDF that the Rx logo makes.

## Expected
Preview, paper, PDF and fax have the same content. Only a fax has the fax line.

## Actual
- Paper: clinic address with province, and the clinic's fax number. PDF from the Rx logo: neither of them, but the fax line at the bottom.

## Cause
- Paper and PDF build the address in two places, and the PDF part has no province: [Preview2.jsp 359-361](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/Preview2.jsp#L359-L361), [FrmCustomedPDFServlet.java 1309-1311](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/form/pdfservlet/FrmCustomedPDFServlet.java#L1309-L1311).
- The clinic's fax number is passed to the PDF of the Rx logo as an empty value: [Preview2.jsp 413](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/Preview2.jsp#L413). The fax takes it from the clinic's record: [FrmCustomedPDFServlet.java 1319](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/form/pdfservlet/FrmCustomedPDFServlet.java#L1319).
- The fax line is drawn on every PDF: [FrmCustomedPDFServlet.java 1096-1100](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/form/pdfservlet/FrmCustomedPDFServlet.java#L1096-L1100).

## Acceptance criteria
- [ ] The clinic's fax number is the same on paper, PDF and fax, on every page size.
- [ ] The clinic address has the province on paper, PDF and fax.
- [ ] The fax line stands on faxes only.
- [ ] Nothing else on the prescription changes.
- [ ] `FrmCustomedPDFServletUnitTest` checks the clinic block of the PDF and of the fax, and that only a fax has the fax line.

## Context
- Checked on: `release/2026.08` at `32c5f4f151`, installed from its Debian packages on Ubuntu 26.04 with synthetic data (province, fax number and fax line). No fax was sent.
- Also on `develop` at `01eeb01d95`: yes, by reading; the drawing code is now in `PrescriptionPdfComposer.java`.
- Related: #7311 (prescriber block of the same PDF), #6915 (other defects of paper and PDF).
- The planned separate prescribing module (CARLOS Rx) must not copy this: there is one description of the prescription, and print, PDF and fax are made from it.
