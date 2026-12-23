# Rx: A patient's pharmacy cannot be added, moved or removed with the keyboard

> **Draft, not filed.** Priority: low. For: `carlos-emr/carlos`. Group: no repair of its own: any time, or together with a change nearby. Text checked by a second reader.

## What happens
Each patient has a list of preferred pharmacies, and the first one is put on new prescriptions. A person who works with the keyboard instead of a mouse can search the clinic's pharmacies, but cannot give one of them to the patient. "Move Up", "Remove from List" and "Move Down" cannot be reached either. In the clinic's list the keyboard reaches only "Edit" and "Delete", which change the pharmacy for the whole clinic.

## Steps to reproduce
1. Open Rx for a FAKE patient and choose "Pharmacy:" at the top of the page.
2. Type the name of a pharmacy that the patient does not have into "Pharmacy Name", so that one row is left, and press Enter.
3. Go through the rest of the page with the Tab key.
4. Click the same row with the mouse.

## Expected
Every action of the page that works with a mouse can be reached with Tab and pressed with Enter or the space bar.

## Actual
Enter does nothing. Tab stops at the search boxes, "View More", "Edit" and "Delete", but never at a pharmacy, "Move Up", "Remove from List" or "Move Down". The mouse click adds the pharmacy at once.

## Cause
These actions hang on plain table rows and cells. They have no place in the Tab order and no role, so a screen reader is not told that they can be pressed:
- a row of the clinic's list: [SelectPharmacy2.jsp 639](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/SelectPharmacy2.jsp#L639), [SelectPharmacy2.jsp 312](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/SelectPharmacy2.jsp#L312)
- "Move Up", "Remove from List" and "Move Down": [SelectPharmacy2.jsp 143-145](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/SelectPharmacy2.jsp#L143-L145), [SelectPharmacy2.jsp 185-187](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/SelectPharmacy2.jsp#L185-L187), [SelectPharmacy2.jsp 191-193](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/SelectPharmacy2.jsp#L191-L193)

## Acceptance criteria
- [ ] With Tab, Enter and the space bar alone a person can add a pharmacy to the patient, move it up and down, and remove it.
- [ ] These controls are buttons, and their name for a screen reader contains the name of the pharmacy.
- [ ] A mouse click anywhere on a row still adds the pharmacy. "Edit" and "Delete" still do not add it.
- [ ] `scripts/gap-encounter-rx-pharmacy-order-playwright-checks.js` adds, moves and removes a pharmacy with the keyboard as well.

## Context
- Checked on: `release/2026.08` at `32c5f4f151`, installed from its Debian packages on Ubuntu 26.04 with synthetic data. No screen reader was used.
- Also on `develop` at `01eeb01d95`: yes, the same lines.
- Related: #5058 (closed; the same kind of fault in the date calendar), and the tickets [output-24](output-24.md) ("Moving a preferred pharmacy can stop halfway, or drop one from the list, without a clear message") (same functions, so best done together) and [rest-10](rest-10.md) ("The 'more' part of a prescription card cannot be opened with the keyboard").
- The planned separate prescribing module (CARLOS Rx) must not copy this: every action is a real button with a name and a Tab stop, so a whole prescription, choice of the pharmacy included, can be written without a mouse.
