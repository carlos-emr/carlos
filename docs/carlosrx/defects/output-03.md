# Rx: The date on a printed prescription is one drug's Start Date and depends on the order of adding drugs

> **Draft, not filed.** Priority: high. For: `carlos-emr/carlos`. Group: [repair 9](README.md#repair-9). Text checked by a second reader.

## What happens
The date at the top of a printed prescription is not the day it was written. It is the Start Date of the drug that stands first on the paper. If a drug's Start Date is set back, for example to record when the patient first took it, the whole prescription looks that old. The pharmacy may refuse it, or count the days from the wrong date. The Written Date that the prescriber sees on the card is never printed.

## Steps to reproduce
1. Open Rx for a FAKE patient. Add ramipril, then metformin. Give metformin a Start Date one week ago and leave ramipril on today. The Written Date is today for both ("more" shows these fields).
2. Press "Save And Print" and look at the date on the prescription.
3. Do the same again, but add metformin first.

## Expected
The prescription shows the day on which it was written, in both cases.

## Actual
With today = 22 December 2026: "December 15, 2026" in the first case and "December 22, 2026" in the second. Only the order of adding was changed. The PDF from the Rx logo shows the same date as the paper. The "Reprint" list also names a prescription by a drug's Start Date.

## Cause
- For a saved prescription the preview takes the Start Date (`rxDate`) of the first drug: [Preview2.jsp 189-192](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/Preview2.jsp#L189-L192). The next branch, for an unsaved one, has another rule, today or a later Start Date: [Preview2.jsp 199-207](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/Preview2.jsp#L199-L207).
- The fax has its own rule, the latest Start Date of all drugs, so fax and paper of one prescription can show different dates: [FrmCustomedPDFServlet.java 1294-1301](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/form/pdfservlet/FrmCustomedPDFServlet.java#L1294-L1301). Its comment says that the preview does the same, which is not so for a saved prescription.
- The heading in the "Reprint" list uses the same field: [SearchDrug3.jsp 1075](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/SearchDrug3.jsp#L1075).

## Acceptance criteria
- [ ] Paper, PDF and fax of one prescription show one and the same date: the day on which it was written.
- [ ] A Start Date in the past or in the future does not change that date, and neither does the order of the drugs.
- [ ] A reprint shows the original date. The "Reprint" list names the prescription by it.
- [ ] `FrmCustomedPDFServletUnitTest.shouldBindRxDate_toLatestRecordDrugDate` is changed to the new rule (on `develop` also the test of the same name in `PrescriptionPdfComposerUnitTest`). A browser check prescribes two drugs with different Start Dates in both orders and compares the date on the preview and in the PDF.

## Context
- Checked on: `release/2026.08` at `32c5f4f151`, installed from its Debian packages on Ubuntu 26.04 with synthetic data. No fax was sent; the rule for the fax is read from the code and its test.
- Also on `develop` at `01eeb01d95`: yes, `Preview2.jsp` is the same here and `PrescriptionPdfComposer.java` (lines 720-727) has the fax rule.
- Related: #6915 (other defects of the printed prescription).
- The planned separate prescribing module (CARLOS Rx) must not copy this: a prescription has one written date of its own, all outputs print it, and a different start date is printed with the drug it belongs to.
