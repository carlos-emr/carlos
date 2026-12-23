# Rx: "Add to Favorites" drops "Substitution Not Allowed" and clears unsaved entries on every open card

> **Draft, not filed.** Priority: medium. For: `carlos-emr/carlos`. Group: [repair 7](README.md#repair-7). Text checked by a second reader.

## What happens
A prescriber ticks "Substitution Not Allowed" on a card and presses "F" (Add to Favorites) to keep the prescription as a favourite. The favourite is stored without that tick, and nothing says so, so the next prescription from it allows a substitution. The page also loads again after the favourite is saved. What was entered on the open cards and not saved yet, such as Long Term, the comment, the protocol and a changed start date, is then gone on every card, not only on the one that became a favourite.

## Steps to reproduce
1. In Rx, add `RAMIPRIL 10MG` and `METFORMIN 500MG` for a FAKE patient, and type directions on both cards.
2. On both cards set Long Term to "Yes", open "more", tick "Substitution Not Allowed", type a comment and change the start date.
3. On the first card press "F" and give the favourite a name.
4. Look at both cards.
5. Press "Reset", choose the new favourite, and save and print.

## Expected
The favourite keeps what the card shows. No other card changes.

## Actual
- After step 3 the page loads again. On both cards Long Term is back to "Unknown", the no-substitution tick, the comment and the protocol are empty, and the start date is today again. The directions, the repeats and the note to the pharmacy stay. No message tells about the loss, and none says that the favourite was saved.
- The favourite is stored with "No Subs" off. The new card has no tick, and the paper does not say "SUBSTITUTION NOT ALLOWED".
- Control: tick "No Subs" in the favourites editor and save. Now the card and the paper have it, so the value is lost at "F".

## Cause
- The tick is a plain checkbox. It is sent only when the prescription is saved: [prescribe.jsp 549-550](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/prescribe.jsp#L549-L550).
- Only some fields are sent to the server when they change (method, route, frequency, dose, duration, repeats, pharmacy note, PRN): [RxWriteScript2Action.java 1586-1672](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/prescript/pageUtil/RxWriteScript2Action.java#L1586-L1672).
- "F" waits for these changes, but sends no other field of the card. The server builds the favourite from its own copy of the card: [SearchDrug3.jsp 2624-2626](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/SearchDrug3.jsp#L2624-L2626), [RxPrescriptionData.java 2416-2417](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/prescript/data/RxPrescriptionData.java#L2416-L2417).
- After the save, the page opens itself again from that server copy: [SearchDrug3.jsp 2629](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/SearchDrug3.jsp#L2629).

## Acceptance criteria
- [ ] A favourite made from a card with "Substitution Not Allowed" has "No Subs" on. The next card and the paper have it too.
- [ ] After "F", every open card keeps its unsaved entries: Long Term, no-substitution, comment, protocol, dates, indication and the other fields behind "more".
- [ ] The page confirms that the favourite was saved, and the new favourite appears in the left column.
- [ ] Unchanged: a refused save leaves the cards alone and shows its message.
- [ ] `scripts/gap-encounter-rx-add-favourite-playwright-checks.js` ticks the box on one card, fills a second card, presses "F", and then reads the favourite and both cards.

## Context
- Checked on: `release/2026.08` at `32c5f4f151`, installed from its Debian packages on Ubuntu 26.04 with synthetic data.
- Also on `develop` at `01eeb01d95`: yes, the same lines in the pages; the server part has the same field list.
- Related: #6915 (other faults of the prescription draft; this one is not in its list), and the ticket [card-04](card-04.md) ("Deleting a drug, leaving the page or closing Rx silently drops most entries on the open cards") (the same loss in other places).
- The planned separate prescribing module (CARLOS Rx) must not copy this: a card is saved as a draft with all its fields, a favourite is made from exactly what the card shows, and saving a favourite never reloads the page.
