# Rx: A favourite leaves out the pharmacy note, Long Term and other fields, and does not say so

> **Draft, not filed.** Priority: medium. For: `carlos-emr/carlos`. Group: [repair 14](README.md#repair-14). Text checked by a second reader.

## What happens
A favourite is meant to repeat a prescription. It keeps the drug, the directions, the quantity and the repeats, but not the note to the pharmacy ("Special Instructions" on the card), not Long Term, and none of the fields listed below. Nothing says so, neither when the favourite is made nor when it is used. A prescriber who relies on it for "please blister pack" sends prescriptions without that note, and a long-term drug is no longer marked as one.

## Steps to reproduce
1. In Rx, add `RAMIPRIL 10MG` for a FAKE patient with "Take 1 cap PO daily x 30 days" and 3 repeats.
2. Open "Show/Hide Special Instructions", type "FAKE please blister pack", and set Long Term to "Yes".
3. Press "F", name the favourite, then press "Reset".
4. Choose the favourite, then save and print.

## Expected
The favourite keeps what belongs to a template, or the page names what it does not keep before the favourite is saved.

## Actual
Directions, quantity and repeats come back. The note to the pharmacy is empty on the card and on the paper, and Long Term is "Unknown". There is no message.

## Cause
- The table has no column for these fields: [V1__baseline_schema.sql 3215-3244](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/database/mysql/migration/common/V1__baseline_schema.sql#L3215-L3244). Missing are the pharmacy note, Long Term, treatment type, indication, refill duration and quantity, dispense interval, protocol, comment, pick-up date and time, and the outside prescriber.
- The favourite is made from, and turned back into, only the fields that the table holds: [RxPrescriptionData.java 2416-2426](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/prescript/data/RxPrescriptionData.java#L2416-L2426), [RxPrescriptionData.java 298-326](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/prescript/data/RxPrescriptionData.java#L298-L326).

## Acceptance criteria
- [ ] The pharmacy note and Long Term of a card are stored with the favourite, shown in the favourites editor, and filled in on a card made from it. The note is on the paper.
- [ ] For each other field in the list it is decided whether it belongs to a template. Fields of one visit (dates, pick-up, comment) stay out.
- [ ] When "F" is pressed on a card that has a value which is not kept, the page names that field.
- [ ] Unchanged: favourites made before the change work as today.
- [ ] Copies made with "Copy to my Favorites" and the favourites in the REST service carry the new fields.
- [ ] `scripts/gap-encounter-rx-add-favourite-playwright-checks.js` sets a pharmacy note and Long Term, presses "F", and finds both on the next card. `RxFavoriteWriteUnitTest` covers the new fields.

## Context
- Checked on: `release/2026.08` at `32c5f4f151`, installed from its Debian packages on Ubuntu 26.04 with synthetic data (pharmacy note and Long Term). The other fields were read in the code, not run.
- Also on `develop` at `01eeb01d95`: yes, the same table and the same code.
- Related: #5056 (closed; a renewal dropped the comment in the same silent way), and the ticket [rest-03](rest-03.md) ("'Add to Favorites' drops 'Substitution Not Allowed' and clears unsaved entries on every open card") (a field that the table does have).
- The planned separate prescribing module (CARLOS Rx) must not copy this: a favourite stores every field that belongs to a template, and the page names each filled field that it will not keep.
