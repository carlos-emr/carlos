# Rx: The "more" part of a prescription card cannot be opened with the keyboard

> **Draft, not filed.** Priority: medium. For: `carlos-emr/carlos`. Group: no repair of its own: any time, or together with a change nearby. Text checked by a second reader.

## What happens
A person who works with the keyboard cannot use a large part of the prescription card. The Tab key skips "more", the delete cross, "F" (add to favourites), the drug name, "Show/Hide Special Instructions", and the links with examples and help for the directions. The part behind "more" starts closed, so its 24 fields can only be filled with a mouse. Among them are Start Date, Written Date, "Substitution Not Allowed", the refill duration, "Dispense Interval", "Pickup Date", "Prescribed by Outside Provider" and "Comment".

## Steps to reproduce
1. In Rx, stage a drug for a FAKE patient.
2. Put the cursor in the drug name search box and go through the card with the Tab key only.
3. Try to set "Substitution Not Allowed", to change the start date, to add the card to the favourites, or to remove the card.

## Expected
Every control of the card that works with a mouse can be reached with Tab and pressed with Enter or the space bar.

## Actual
Tab stops at the indication, the directions, quantity, repeats, Long Term, method, route, frequency, minimum, maximum, duration and unit. It never stops at the controls named above, so none of the four things in step 3 can be done.

Two things work without a mouse, but the card does not say so. Enter in the directions opens the note to the pharmacy, and "PRN" can be typed in the directions.

## Cause
These controls carry `tabindex="-1"`, which takes them out of the Tab order:
- delete cross, "F", "more" and the drug name: [prescribe.jsp 280-290](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/prescribe.jsp#L280-L290)
- "Show/Hide Special Instructions": [prescribe.jsp 351](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/prescribe.jsp#L351)
- examples and help for the directions: [prescribe.jsp 360-364](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/prescribe.jsp#L360-L364)
- the PRN mark, which can be switched with a click: [prescribe.jsp 472](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/prescribe.jsp#L472)

The part behind "more" starts closed: [prescribe.jsp 476](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/prescribe.jsp#L476).

## Acceptance criteria
- [ ] With Tab, Enter and the space bar alone a person can open "more", fill every field in it, add the card to the favourites, open the note to the pharmacy, switch PRN, rename a custom drug and remove the card.
- [ ] These controls are buttons with a name that a screen reader can say. "more" and "Show/Hide Special Instructions" tell whether they are open.
- [ ] The quick way stays: after a drug is chosen the cursor is in the directions, and the new stops come after the fields that are used on every prescription.
- [ ] Enter in the directions still opens the note to the pharmacy.
- [ ] `scripts/rx-search-keyboard-playwright-checks.js` goes on after the drug is staged: it opens "more" by keyboard, sets "Substitution Not Allowed", and removes the card.

## Context
- Checked on: `release/2026.08` at `32c5f4f151`, installed from its Debian packages on Ubuntu 26.04 with synthetic data.
- Also on `develop` at `01eeb01d95`: yes, the same lines.
- Related: #2253 asks to turn such links into real buttons for another reason; it does not mention that Tab skips them. The ticket [card-19](card-19.md) ("20 of the 38 boxes on a prescription card have no label that a screen reader can say") covers the names of the boxes.
- The planned separate prescribing module (CARLOS Rx) must not copy this: every control is a real button or field with a name and a Tab stop, and one whole prescription can be written without a mouse.
