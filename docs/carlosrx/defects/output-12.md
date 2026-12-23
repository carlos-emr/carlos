# Rx: A drawn signature that is not saved, or is still being saved, is dropped without a word

> **Draft, not filed.** Priority: medium. For: `carlos-emr/carlos`. Group: [repair 11](README.md#repair-11). Text checked by a second reader.

## What happens
A signature counts only after a second button, "Save", below the drawing. If the user draws, forgets that button and presses "Print", the paper comes out unsigned. If a stamp is on file, the stamp is printed instead of what was just drawn. The same happens for a moment after "Save", while the picture is still on its way to the server. A click beside the window or the Esc key closes the window and the drawing is lost. No message appears in any of these cases.

## Steps to reproduce
1. Open Rx for a FAKE patient, prescribe a drug and press "Save And Print".
2. Draw a signature, do not press "Save", and press "Print". Look at the paper.
3. Draw again and press Esc, or click once beside the window. Open Rx again, press "Reprint" and look for the signature.
4. On a slow line: draw, press "Save" and then "Print" at once.

## Expected
Before printing or closing, the page says that the signature is not saved yet and offers to save it. While it is being saved, "Print" waits.

## Actual
- Step 2: unsigned paper, or the stamp. No message.
- Step 3: the window closes without a question, and nothing is stored.
- Step 4: with an answer that took 2.5 seconds, "Print" was active and printed the empty signature line. The signature was stored afterwards.

## Cause
- "Print" does not look at the state of the signature: [ViewScript2.jsp 721-757](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/ViewScript2.jsp#L721-L757). The button for the half-letter PDF does, but only while the signature is being saved: [ViewScript2.jsp 1415-1431](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/ViewScript2.jsp#L1415-L1431).
- A new line on the pad marks the signature as changed, but it also switches off the warning for leaving the page: [ViewScript2.jsp 1382-1393](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/ViewScript2.jsp#L1382-L1393).
- The print window can be closed by Esc or by a click beside it, and nothing asks the page inside: [SearchDrug3.jsp 1353](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/SearchDrug3.jsp#L1353), [SearchDrug3.jsp 2334-2337](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/SearchDrug3.jsp#L2334-L2337).

## Acceptance criteria
- [ ] With a drawing that is not saved, "Print", the PDF buttons, "Print & Add", the fax buttons and closing the window all ask first. The user can save, throw away or go back.
- [ ] While the signature is being saved, "Print" waits, or is disabled with the reason beside it.
- [ ] When a stamp is on file and a new signature is drawn, the paper shows the one the user chose.
- [ ] Without a drawing, print and close work as today, with no extra question.
- [ ] `scripts/prescription-signature-playwright-checks.js` covers: draw then print, draw then Esc, and print during a slow save. `scripts/rx-signature-association.test.js` covers the state of the button.

## Context
- Checked on: `release/2026.08` at `32c5f4f151`, installed from its Debian packages on Ubuntu 26.04 with synthetic data. The slow answer was made in the browser.
- Also on `develop` at `01eeb01d95`: yes, the same code.
- Related: #5005 (closed; correcting a prescription after closing this window with X or Esc).
- The planned separate prescribing module (CARLOS Rx) must not copy this: a drawn signature is saved by the step that uses it, and no way of printing or leaving drops it without a question.
