# Rx: Deleting a drug, leaving the page or closing Rx silently drops most entries on the open cards

> **Draft, not filed.** Priority: high. For: `carlos-emr/carlos`. Group: [repair 7](README.md#repair-7). Text checked by a second reader.

## What happens
A prescriber fills in a card: Long Term, Substitution Not Allowed, a comment, an indication, a pick-up date, an earlier start date. Then an old drug is deleted in the list, the drug on the card is renamed, the allergy page is opened, or Rx is closed and opened again. The card is still there with its drug, directions and quantity, but all those other entries are gone. Nothing asks before, and nothing says so afterwards. Most of these fields are behind "more", so the loss is easy to miss and the prescription is saved without them.

## Steps to reproduce
1. Open Rx for a FAKE patient who has one old drug in the list. Add `METFORMIN 500MG` with "Take 1 tab PO BID x 30 days".
2. Set Long Term to "Yes" and pick an indication from the list. Open "more", tick "Substitution Not Allowed", type a comment and a protocol, enter a pick-up date and set the Start Date to three weeks ago.
3. Press "Del" beside the old drug and confirm.
4. Open "more" on the card again.
5. Repeat step 2, then change the name of the drug on the card. Repeat it again, then open the allergy page (the "+" beside "Active Allergies" in the left column) and go back.

## Expected
All entries are still on the card. If one cannot be kept, the page asks before it is lost.

## Actual
- After "Del", after renaming, after coming back from the allergy page, after a reload and after closing and opening Rx: Long Term is "Unknown" again, and the Start Date is today again. Gone are the tick, the comment, the protocol, the pick-up date, the indication, the last refill date, the outside provider, the dispense interval, the status, the treatment type and the refill duration and quantity. No message.
- When Rx is closed while the cursor is still in the directions box, the new directions are lost too.
- Drug, directions, special instruction, quantity, repeats and the dose line are kept.

## Cause
- While the prescriber types, the server learns the directions and the quantity, and from the other boxes only these: the dose line, repeats, special instruction and PRN: [RxWriteScript2Action.java 1586-1672](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/prescript/pageUtil/RxWriteScript2Action.java#L1586-L1672). All others are read for the first time when the prescription is saved: [RxWriteScript2Action.java 1944-2105](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/prescript/pageUtil/RxWriteScript2Action.java#L1944-L2105).
- "Del" loads the page again after the drug is deleted: [SearchDrug3.jsp 2016-2022](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/SearchDrug3.jsp#L2016-L2022). Renaming replaces the card with a new one from the server: [SearchDrug3.jsp 1866-1880](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/SearchDrug3.jsp#L1866-L1880).
- When the page is loaded, it draws the cards from the server's copy: [SearchDrug3.jsp 1911-1917](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/SearchDrug3.jsp#L1911-L1917). It has no question before it is left.

## Acceptance criteria
- [ ] After "Del", renaming, a visit to another Rx page, a reload, and closing and opening Rx, every field of every open card is as it was before.
- [ ] If something cannot be kept, the page asks before it is lost.
- [ ] Unchanged: "Reset", the X of a card and a completed save still clear the drafts, and a draft never appears at another patient.
- [ ] `scripts/rx-delete-drug-playwright-checks.js` fills every field of a card, deletes another drug and compares all fields. `scripts/rx-drug-rename-playwright-checks.js` does the same for a renamed drug, and one check closes and reopens Rx.

## Context
- Checked on: `release/2026.08` at `32c5f4f151`, installed from its Debian packages on Ubuntu 26.04 with synthetic data.
- Also on `develop` at `01eeb01d95`: yes, the same in the page; the server part has the same field list at other lines.
- Related: the ticket [rest-03](rest-03.md) ("'Add to Favorites' drops 'Substitution Not Allowed' and clears unsaved entries on every open card") describes the same loss for that button. Keeping every field in the draft would solve both. #6915 (item `W2B-D05-04`: the sort arrows clear the cards completely).
- The planned separate prescribing module (CARLOS Rx) must not copy this: every field of a card is part of the stored draft from the moment it is entered, and leaving, reloading or changing the list never alters a card.
