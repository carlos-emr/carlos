# Rx: After the Long Term switch was used, a reprint lists that drug twice

> **Draft, not filed.** Priority: high. For: `carlos-emr/carlos`. Group: [repair 9](README.md#repair-9). Text checked by a second reader.

## What happens
Turning the Long Term switch of a drug on or off in the medication list adds a second copy of the drug to the old prescription. When that prescription is reprinted, the same drug, directions and quantity stand on the paper twice. Nothing shows that one of the two lines is an old version. A pharmacist could dispense the drug twice. A fax reads the same rows.

## Steps to reproduce
1. Open Rx for a FAKE patient. Prescribe ramipril 10 mg, "Take 1 cap PO daily x 30 days", quantity 30, and press "Save And Print". Close the window.
2. In the medication list, turn on the Long Term switch of this drug and press OK at the question "Change medication long term status?".
3. Open Rx again, press "Reprint" and choose the prescription.

## Expected
The reprint shows the drug once, as it was prescribed.

## Actual
The "Reprint" list went from one line to two for this prescription. The prescription shows "RAMIPRIL 10MG / Take 1 cap PO daily x 30 days / Qty:30 Repeats:0" two times, on paper and in the PDF from the Rx logo. Every further use of the switch adds one more: on and off again gave three. A second drug of the same prescription, whose switch was not used, was printed once.

## Cause
- The switch saves a new row under the same script number and archives the old row: [RxWriteScript2Action.java 2619-2625](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/prescript/pageUtil/RxWriteScript2Action.java#L2619-L2625). Only an imported drug is changed in its own row: [RxWriteScript2Action.java 2611-2616](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/prescript/pageUtil/RxWriteScript2Action.java#L2611-L2616).
- Reprint and fax load every row of the script number, archived or not: [DrugDaoImpl.java 549-557](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/commn/dao/DrugDaoImpl.java#L549-L557), [RxRePrescribe2Action.java 224-241](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/prescript/pageUtil/RxRePrescribe2Action.java#L224-L241), [FrmCustomedPDFServlet.java 1174-1181](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/form/pdfservlet/FrmCustomedPDFServlet.java#L1174-L1181).

## Acceptance criteria
- [ ] After any number of Long Term changes, the "Reprint" list, the paper, the PDF and the fax show each prescribed drug once.
- [ ] A prescription that really holds one product twice, with two sets of directions, still prints both lines.
- [ ] The history keeps the old rows and the reason of the change.
- [ ] Prescriptions that already have such extra rows also print correctly.
- [ ] An integration test uses the switch and checks the rows of the reprint. `scripts/rx-fax-reprint-represcribe-playwright-checks.js` gets the same steps on the page.

## Context
- Checked on: `release/2026.08` at `32c5f4f151`, installed from its Debian packages on Ubuntu 26.04 with synthetic data. No fax was sent; that half is read from the code.
- Also on `develop` at `01eeb01d95`: yes, the switch and the query are the same.
- Related: #5169 (closed; it corrected which fields the switch keeps on the new row, not the number of rows), #6915 (other defects of the medication list and of reprints).
- The planned separate prescribing module (CARLOS Rx) must not copy this: a prescription that was issued is never changed; a mark such as "long term" is kept with the medication, not as a new line of the prescription.
