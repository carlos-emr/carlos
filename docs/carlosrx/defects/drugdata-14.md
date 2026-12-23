# Rx: a limited-use row without a code can be chosen with the keyboard and writes "LU Code:" with no number

> **Draft, not filed.** Priority: medium. For: `carlos-emr/carlos`. Group: [repair 16](README.md#repair-16). Text checked by a second reader.

## What happens
"Limited Use Codes" on a prescription card lists the conditions under which a drug is covered. Some rows have a code, others are only text. Every row has a link in the place of the code, also the rows without one. Such a link is empty: nobody sees it, and the mouse cannot hit it, but the Tab key stops on it. Enter then adds "LU Code: " without a number to the directions, and this is saved and printed on the prescription.

For CELEBREX 200MG the first empty link comes right after the "Duration Unit" box, so a person who works with the keyboard gets there without noticing.

## Steps to reproduce
1. Open the Rx page of a synthetic test patient, choose `CELEBREX 200MG` and enter the directions `Take 1 cap PO daily x 30 days`.
2. Put the cursor in the "Duration Unit" box, press Tab once, then Enter.
3. Press "Save And Print" and read the preview.

## Expected
Only a row with a code can be chosen.

## Actual
After step 2 the directions are `Take 1 cap PO daily x 30 days LU Code: `. The preview shows this line, and it is stored with the drug. Nothing on the screen shows where the cursor is.

The panel has 10 rows for this drug, two of them with a code (316 and 317). In the coverage file that comes with CARLOS, 859 of 1,632 rows have no code, and 296 of 297 groups of drugs have at least one such row.

## Cause
Every row gets the same link, whether it has a code or not:
https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/LimitedUseCode.jsp#L63-L73

The function behind it adds whatever it gets:
https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/SearchDrug3.jsp#L3319-L3321

The browser check leaves the empty links out before it compares the list:
https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/scripts/rx-limited-use-code-persistence-playwright-checks.js#L44-L45

## Acceptance criteria
- [ ] A row without a code is plain text: no link, no stop for the Tab key, and nothing adds an empty code to the directions.
- [ ] Unchanged: a row with a code works by mouse and by keyboard as today. Choosing a code twice still adds it twice; the existing check expects this.
- [ ] Directions that are already stored with an empty "LU Code:" are not changed.
- [ ] `scripts/rx-limited-use-code-persistence-playwright-checks.js` compares all links of the panel with the codes and does not leave out the empty ones.

## Context
- Checked on: `release/2026.08` at `32c5f4f151`, installed from its Debian packages on Ubuntu 26.04 with synthetic data. The rows were counted in the coverage file.
- Also on `develop` at `01eeb01d95`: yes, the same lines in the panel, the page and the check.
- Related: #6488 (closed) and #7051 (merged) corrected how a chosen code is added; neither is about rows without a code.
- The planned separate prescribing module (CARLOS Rx) must not copy this: only what has something to choose is a link or a button.
