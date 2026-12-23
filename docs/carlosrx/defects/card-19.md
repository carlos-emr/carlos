# Rx: 20 of the 38 boxes on a prescription card have no label that a screen reader can say

> **Draft, not filed.** Priority: low. For: `carlos-emr/carlos`. Group: no repair of its own: any time, or together with a change nearby. Text checked by a second reader.

## What happens
A person who uses a screen reader hears only "edit text, blank" on many boxes of a prescription card, among them the directions, the quantity and the repeats. The visible words beside these boxes are not connected to them. That also affects people who use a mouse: a click on the word "Substitution Not Allowed" does not set the tick, one has to hit the small box.

## Steps to reproduce
1. In Rx for a FAKE patient, add `METFORMIN 500MG` and open "more".
2. Click on the words "Qty/Mitte", "Repeats" and "Substitution Not Allowed". Or read the names of the boxes in the accessibility view of the browser.
3. Add a second drug and look for ids that are used twice.

## Expected
Each box has a name that belongs to it, and a click on the name goes to the box.

## Actual
20 of 38 boxes have no name: coding system of the indication, directions, quantity, repeats, refill duration, refill quantity, dispense interval, outside provider, non-authoritative, substitution not allowed, start date and its "unknown", last refill date, written date, protocol, pickup date, pickup time, comment, treatment type and status. The three choices of "Long Term", "Past Medication" and "Patient Compliance" are read as "Yes", "No", "Unknown" without the question. With two cards open, the ids `pastMedSelection` and `patientCompliantSelection` are on the page twice.

## Cause
- The words are plain text or a label without a target: [prescribe.jsp 387-398](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/prescribe.jsp#L387-L398), [prescribe.jsp 478-494](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/prescribe.jsp#L478-L494), [prescribe.jsp 545-563](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/prescribe.jsp#L545-L563). The two boxes that appear for an outside provider are built the same way: [prescribe.jsp 506-514](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/prescribe.jsp#L506-L514).
- The directions have only the link "Show/Hide Special Instructions" before them: [prescribe.jsp 351-360](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/prescribe.jsp#L351-L360). The status list has nothing: [prescribe.jsp 599](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/prescribe.jsp#L599).
- Two groups use an id without the number of the card, and their label points to a `span`, which cannot take it: [prescribe.jsp 519-521](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/prescribe.jsp#L519-L521), [prescribe.jsp 533-534](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/prescribe.jsp#L533-L534).

## Acceptance criteria
- [ ] Every box, list and tick of the card has its own name, and a click on the words goes to the box.
- [ ] The three groups of choices say their question.
- [ ] No id appears twice when several cards are open.
- [ ] Unchanged: names and values that the page sends, and the look of the card.
- [ ] `scripts/rx-card-options-playwright-checks.js` opens two cards, finds every box by its label and fails when one has no name or an id is used twice.

## Context
- Checked on: `release/2026.08` at `32c5f4f151`, installed from its Debian packages on Ubuntu 26.04 with synthetic data. The names were read from the accessibility tree of the browser, not with a screen reader.
- Also on `develop` at `01eeb01d95`: yes, the same lines.
- Related: the ticket [rest-10](rest-10.md) ("The 'more' part of a prescription card cannot be opened with the keyboard") covers the links that the Tab key skips.
- The planned separate prescribing module (CARLOS Rx) must not copy this: every field is built with its label, and a check fails for a field without a name.
