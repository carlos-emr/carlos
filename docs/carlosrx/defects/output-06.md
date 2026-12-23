# Rx: The print count and "Reprint by" do not match what was printed

> **Draft, not filed.** Priority: medium. For: `carlos-emr/carlos`. Group: [repair 9](README.md#repair-9). Text checked by a second reader.

## What happens
A prescription that was only saved is already listed with "1 Print(s)". A real print is not counted, but opening a prescription to look at it is. The first paper a patient gets can therefore say "Reprint by ..., Times Printed: 2". A pharmacy may take it for a duplicate and refuse it. The print history shows prints that never happened.

## Steps to reproduce
1. Open Rx for a FAKE patient, prescribe a drug and press "Save", not "Save And Print".
2. Open Rx again and press "Reprint". The new prescription shows "1 Print(s)". Press that text: "Prescription Print History" names a date and a provider.
3. Choose the prescription and look at it. Close it without printing, open it again.

## Expected
"Save" counts as no print. Looking counts as no print. "Reprint by" only stands on a paper that was printed or faxed before.

## Actual
- After "Save" only: "1 Print(s)", and the history names a print.
- The first time it is opened, the paper says "Reprint by Delta FAKE-Doctor / Originally Printed: 2026-12-22 / Times Printed: 2".
- Pressing "Print" does not change the count.

## Cause
- Every save stores today as the date printed: [RxPrescriptionData.java 748-753](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/prescript/data/RxPrescriptionData.java#L748-L753). A prescription without any reprint counts as one print: [RxPrescriptionData.java 560-566](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/prescript/data/RxPrescriptionData.java#L560-L566).
- Opening from "Reprint" adds a print: [RxRePrescribe2Action.java 243-246](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/prescript/pageUtil/RxRePrescribe2Action.java#L243-L246), [RxPrescriptionData.java 2265-2285](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/prescript/data/RxPrescriptionData.java#L2265-L2285).
- The reprint lines on the paper depend on these values only: [Preview2.jsp 627-646](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/Preview2.jsp#L627-L646). "Print" is the browser's own print call: [ViewScript2.jsp 747](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/ViewScript2.jsp#L747).

## Acceptance criteria
- [ ] "Save" alone gives 0 prints and no line in the print history.
- [ ] Opening a prescription does not change the count.
- [ ] Starting a print, a PDF or a fax from the print window is counted once. The wording says "print started" where the program cannot know more.
- [ ] "Reprint by", "Originally Printed" and "Times Printed" appear only when an earlier print or fax is recorded.
- [ ] Old records keep their dates. An integration test covers save, open, print and second print, and `scripts/rx-fax-reprint-represcribe-playwright-checks.js` checks the texts on the paper.

## Context
- Checked on: `release/2026.08` at `32c5f4f151`, installed from its Debian packages on Ubuntu 26.04 with synthetic data.
- Also on `develop` at `01eeb01d95`: yes, the same code.
- Related: #7309 (the PDF names the wrong person in the reprint line; it does not describe the counts), #6915 (item MED1-D05-05, an empty row in the print history).
- The planned separate prescribing module (CARLOS Rx) must not copy this: the count goes up when an output is made (print, PDF, fax), not when a prescription is saved or looked at.
