# Rx: On half letter, A5 or A6 a longer prescription prints a signed second sheet without the patient's name

> **Draft, not filed.** Priority: high. For: `carlos-emr/carlos`. Group: [repair 9](README.md#repair-9). Text checked by a second reader.

## What happens
"Print" sends the prescription to the browser's printer. On small paper a prescription with about five drugs needs a second sheet. That sheet has a signature and the prescriber's name, but no patient, no date and no clinic. On a reprint the second sheet can have nothing but the signature, while the first sheet, with the patient and the drugs, is not signed. A pharmacy may refuse such sheets, and a signed sheet without a patient's name should never leave the clinic. On Letter paper the prescription is complete.

## Steps to reproduce
1. Open Rx for a FAKE patient. Prescribe five drugs, each with the directions "Take 1 tab PO daily x 30 days with food and a full glass of water, do not stop without calling the clinic". Press "Save And Print" and sign.
2. Press "Print", choose half letter (5.5 x 8.5 inch), A5 or A6 in the browser's print dialog, and look at both pages.
3. Open Rx again, press "Reprint", choose this prescription and print it in the same way.

## Expected
Every sheet names the patient, the date and the prescriber, and shows that there is another sheet. A signature never stands on a sheet without the patient.

## Actual
- First print: page 1 is complete, with four drugs. Page 2 has the fifth drug, the signature and the prescriber's name, but no patient, no date and no clinic.
- Reprint: page 1 has the patient and all five drugs, but no signature. Page 2 has only the signature, the prescriber's name and the lines "Reprint by ...". With four drugs it is the same.
- On Letter the same prescription is one complete page. Ten drugs make two pages on Letter, and both have the patient, the date and the signature.

## Cause
- The paper is one table. Its head (clinic, patient, date) and its foot (signature, prescriber) are meant to repeat on every page: [Preview2.jsp 349-350](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/Preview2.jsp#L349-L350), [Preview2.jsp 566](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/Preview2.jsp#L566).
- A browser repeats such rows only while they are small compared with the page. In these tests the limit was about a quarter of the printable height. A half letter page has about 740 pixels. The head has 219 and is never repeated there. The foot has 145 and is repeated, but with the reprint lines it has 220 and is not.
- The page has no print rules for small paper: [Preview2.jsp 128-153](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/Preview2.jsp#L128-L153).
- The PDF from the Rx logo is drawn by other code and does repeat patient, date, clinic and prescriber on every page (seen with eight drugs on half letter).

## Acceptance criteria
- [ ] With 1, 5 and 10 drugs with long directions, as a first print and as a reprint, on Letter, half letter, A5 and A6: every page shows the patient's name, the date and the prescriber. When there is more than one page, each says "page x of y".
- [ ] No page has a signature without the patient and at least one drug.
- [ ] A one-page prescription looks as before.
- [ ] A browser check prints the preview to PDF on these sizes and reads the text of each page, for example in `scripts/rx-print-remove-pharmacy-playwright-checks.js` or a new check beside it.

## Context
- Checked on: `release/2026.08` at `32c5f4f151`, installed from its Debian packages on Ubuntu 26.04 with synthetic data. The pages were made by Chromium's print engine with margins of 10 mm. Other browsers were not tried.
- Also on `develop` at `01eeb01d95`: yes, the table is the same (code compared, not run).
- Related: #6915 (pages of long prescriptions in the PDF), and the ticket [output-01](output-01.md) ("On the prescription PDF, a signature drawn on the pad covers the repeats or the end of the note") (until that is corrected, the PDF is no full way round).
- The planned separate prescribing module (CARLOS Rx) must not copy this: print, PDF and fax are one document, made on the server for the chosen paper size, with patient, date, prescriber and "page x of y" on every page.
