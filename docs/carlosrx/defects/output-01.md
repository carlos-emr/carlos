# Rx: On the prescription PDF, a signature drawn on the pad covers the repeats or the end of the note

> **Draft, not filed.** Priority: high. For: `carlos-emr/carlos`. Group: [repair 9](README.md#repair-9). Text checked by a second reader.

## What happens
When a prescription is signed on the signature pad and turned into a PDF, the signature picture is drawn over the last line of text. With 3 repeats the pharmacy reads "Qty:30 Rep" and then only sees the signature. If the prescription has an additional note, the end of that note is hidden instead, for example "deliver to the side d". The preview and the browser's own print are right, so the prescriber does not notice. Faxes are drawn by the same code.

## Steps to reproduce
1. Open Rx for a FAKE patient. Prescribe ramipril 10 mg, "Take 1 cap PO daily x 30 days", 3 repeats, and press "Save And Print".
2. Draw a signature on the pad and press "Save" below it.
3. Press the Rx logo at the top left of the prescription. It makes the PDF on half letter paper.
4. Do the same again with a longer text in "Additional Notes to add to Rx", for example "FAKE note: blister pack, no childproof caps, deliver to the side door".

## Expected
All text can be read. The signature stands below it.

## Actual
- "Qty:30 Repeats:3" reads "Qty:30 Rep". The unsigned PDF of the same prescription shows the whole line.
- It was the same with 1, 3, 6, 10 and 14 drugs: the last line of every page is covered, on half letter and on Letter. The text is in the file, but the picture lies on top of it.
- A signature stamp with a white background hides the text in the same way. With a see-through stamp the text can be read, but the signature can run over it.
- When the prescriber has the QR code switched on, the signature also covers the lower edge of the code.

## Cause
- The end of the text is measured and the picture is then drawn from 28 pt below to 12 pt above that point, so it always reaches into the last line. The picture from the pad has a white background and hides what is below it: [FrmCustomedPDFServlet.java 1015](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/form/pdfservlet/FrmCustomedPDFServlet.java#L1015), [FrmCustomedPDFServlet.java 1064-1072](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/form/pdfservlet/FrmCustomedPDFServlet.java#L1064-L1072).
- The code means to keep 40 pt free under the last drug or note, but this has no effect: [FrmCustomedPDFServlet.java 1926-1946](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/form/pdfservlet/FrmCustomedPDFServlet.java#L1926-L1946). For a paragraph that is also set to stay together, OpenPDF 3.0.5 reports the same end position with 0 and with 40 pt. Without "keep together" the position is 40 pt lower (tried in a small program).
- No space is kept on the pages before the last one, or below the QR code: [FrmCustomedPDFServlet.java 1910-1911](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/form/pdfservlet/FrmCustomedPDFServlet.java#L1910-L1911).

## Acceptance criteria
- [ ] With one drug, several drugs, an additional note and a QR code, the signature covers no text and no part of the code. This holds on every page, on Letter, A4, A6 and half letter, with a drawn signature and with a stamp.
- [ ] The unsigned PDF and the browser print keep their content.
- [ ] `FrmCustomedPDFServletUnitTest` (on `develop`: `PrescriptionPdfComposerUnitTest`) gets a test that makes signed PDFs and checks, page by page, that the area of the signature picture does not touch any line of text or the QR code.

## Context
- Checked on: `release/2026.08` at `32c5f4f151`, installed from its Debian packages on Ubuntu 26.04 with synthetic data. No fax was sent; that a fax looks the same is read from the code.
- Also on `develop` at `01eeb01d95`: yes, the same code is now in `PrescriptionPdfComposer.java` (lines 442, 498 and 1328-1345).
- Related: #6915 (item W3B-D05-08 covers full pages and page 1 of a long prescription. This happens with one drug too, and the larger bottom margin proposed there does not cure it, because the picture is placed by the last line of text), #7311 (long prescriber names in the same block).
- The planned separate prescribing module (CARLOS Rx) must not copy this: signature, name and footer are normal blocks that follow the last line of text; nothing is drawn at a calculated place over the text.
