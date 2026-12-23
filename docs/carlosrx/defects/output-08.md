# Rx: The greyed Fax button gives the wrong reason, or none

> **Draft, not filed.** Priority: medium. For: `carlos-emr/carlos`. Group: [repair 11](README.md#repair-11). Text checked by a second reader.

## What happens
The print window says "faxing is disabled because no pharmacy fax number is available" and asks the user to choose a pharmacy with a fax number. This also appears when the pharmacy's fax number is printed right beside it. The real reason is then that the clinic has no active fax line. In other cases, for example for an unsigned prescription or a user who may not fax, the buttons are grey and nothing says why. Choosing another pharmacy, as the text advises, does not help.

## Steps to reproduce
1. Use a clinic without an active fax account. Open Rx for a FAKE patient whose preferred pharmacy has a fax number.
2. Prescribe a drug and press "Save And Print".
3. Read the yellow warning and the pharmacy block beside the prescription.

## Expected
One short sentence names the real reason, and who can remove it.

## Actual
The pharmacy block shows "Fax:905-555-0166". The warning beside it says: "Warning: faxing is disabled because no pharmacy fax number is available. To enable faxing, close this window and select a pharmacy with a fax number before trying again." A user with the shipped role `locum`, which has no right to fax, sees the same sentence.

## Cause
- "The pharmacy has a fax number" is taken from the list of clinic fax lines that could send to it. Without a clinic line the answer is always no: [ViewScript2.jsp 1063-1075](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/ViewScript2.jsp#L1063-L1075).
- The warning is shown on that one value and has one fixed text: [ViewScript2.jsp 1496-1500](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/ViewScript2.jsp#L1496-L1500), [ViewScript2.jsp 1564-1566](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/ViewScript2.jsp#L1564-L1566).
- The buttons are also disabled when the user has no right to fax or the prescription has no saved signature. No text says so: [ViewScript2.jsp 1157-1170](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/ViewScript2.jsp#L1157-L1170).

## Acceptance criteria
- [ ] Each of these cases has its own text beside the buttons: no clinic fax line, the user may not fax, no pharmacy chosen, the pharmacy has no usable fax number, the prescription is not signed.
- [ ] When several apply, the one the user can solve is named first. The text for a missing right or a missing line names who to ask.
- [ ] A pharmacy with a fax number is never called a pharmacy without one.
- [ ] The buttons stay disabled in exactly the same cases as today.
- [ ] A browser check covers a clinic without a fax line, a user without the right and an unsigned prescription, for example in `scripts/rx-preview-pharmacy-playwright-checks.js`.

## Context
- Checked on: `release/2026.08` at `32c5f4f151`, installed from its Debian packages on Ubuntu 26.04 with synthetic data. No fax was sent.
- Also on `develop` at `01eeb01d95`: yes, the same conditions and the same text.
- Related: #7336 (a missing right must not look like missing data).
- The planned separate prescribing module (CARLOS Rx) must not copy this: a button that cannot be used says why in words, and each reason has its own check and its own text.
