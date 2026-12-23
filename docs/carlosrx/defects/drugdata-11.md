# Drug search: withdrawn products look exactly like marketed ones in the drug name list

> **Draft, not filed.** Priority: medium. For: `carlos-emr/carlos`. Group: [repair 16](README.md#repair-16). Text checked by a second reader.

## What happens
The list under the drug name box mixes products that are still sold with products that were withdrawn years ago, and shows them alike. About seven of ten product names in the installed catalogue are withdrawn; in the two searches below it is every second entry. The page only says "Inactive Drug Since: ..." on the card, after a product was picked. Then the prescriber has to remove the card and search again.

The page knows the status of every entry in the list, but the colours meant for it are switched off.

## Steps to reproduce
1. Open the Rx page of a synthetic test patient and type `synthroid` in the drug name box.
2. Choose `SYNTHROID TAB 50MCG USP`. The card says "Inactive Drug Since: 1996-09-09".
3. Remove the card, type `synthroid` again and look at the list: nothing sets this entry apart from the others.

## Expected
The list says which products are no longer sold, before one is picked, and in words, not only by a colour.

## Actual
`synthroid` gives 24 entries, 12 of them withdrawn; `ciprofloxacin` gives 50, 25 of them withdrawn. In the page's markup the withdrawn ones have the class `inactiveDrug`, but every entry has the same colour, background and font.

## Cause
The page keeps the flag and puts it in the class of the link:
https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/SearchDrug3.jsp#L2387-L2398
https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/SearchDrug3.jsp#L2581

Both style rules for this class are commented out:
https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/css/searchDrug3.css#L137-L143

## Acceptance criteria
- [ ] A withdrawn product is marked in words in the list, for example "(no longer sold)". A screen reader says it too, and the text is translated.
- [ ] A withdrawn product can still be picked, and the card shows its date as today.
- [ ] Unchanged: marketed products look as they do now, and the added words do not end up in the drug name.
- [ ] Entries for a generic drug (for example `RAMIPRIL 10MG CAPSULE`) are not marked until the drug service reports their status correctly. That is described in a ticket of its own for the drug service.
- [ ] In the page's code the flag is called what it means; today `active` is true for a withdrawn product.
- [ ] `scripts/inactive-drug-status-playwright-checks.js` finds the words in the list before it picks the product, and none on a marketed one. `scripts/rx-drug-search-no-match.test.js` keeps passing.

## Context
- Checked on: `release/2026.08` at `32c5f4f151`, installed from its Debian packages on Ubuntu 26.04 with synthetic data. The share of withdrawn names was counted in the installed drug database.
- Also on `develop` at `01eeb01d95`: yes, the same lines in the page and in the stylesheet.
- Related: #5182 (closed; one of its two proposals was to return withdrawn products "flagged as inactive so the UI can warn"), #7342 (a request for more marks in the same list), carlos-emr/drugref2026#39 (the service does not refresh its list of withdrawn products after an update).
- The planned separate prescribing module (CARLOS Rx) must not copy this: every product in a list says in words when it is no longer sold.
