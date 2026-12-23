# Rx: Nothing says that a prescription was saved, and pressing Save again after printing stores a second one

> **Draft, not filed.** Priority: medium. For: `carlos-emr/carlos`. Group: [repair 7](README.md#repair-7). Text checked by a second reader.

## What happens
After "Save" the cards simply disappear, exactly as they do after "Reset". No message says that the prescription was stored. After "Save And Print" the opposite happens: when the print window is closed, the card is still there and looks unsaved. A user who presses "Save" to be safe, or "Save And Print" again because the window was closed too early, stores the same prescription a second time. The first one is then marked as replaced, and the chart holds two prescriptions for one decision.

## Steps to reproduce
1. In Rx for a FAKE patient, add `RAMIPRIL 10MG` with "Take 1 cap PO daily x 30 days" and press "Save". Watch for a message.
2. Add `METFORMIN 500MG` with "Take 1 tab PO BID x 30 days" and press "Save And Print". Close the print window without changing anything.
3. Look at the card, then press "Save" (or "Save And Print" again).
4. Open Rx again and click "Reprint" above the medication list.

## Expected
The page says that the prescription is saved. A card that was saved and not changed is marked as saved, and saving it again does not make a new prescription.

## Actual
- Step 1: the card goes away and the drug is in the list. The page has no word such as "saved".
- Step 3: the card has no mark that it is saved. Both buttons are accepted and store a second prescription, without a question. One active drug remains; the first row is archived as "represcribed".
- Step 4: "Reprint" lists metformin twice, with the same date and the same text.

## Cause
- After "Save" the page only loads the list again and removes the cards: [SearchDrug3.jsp 3706-3708](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/SearchDrug3.jsp#L3706-L3708).
- After "Save And Print" the card stays, with the numbers it needs to be saved again, and gets no mark: [SearchDrug3.jsp 2261-2280](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/SearchDrug3.jsp#L2261-L2280).
- Keeping the card is on purpose, so that a mistake seen on the print can be corrected (#5005). But the server writes a new row for every card that was saved before, whether it changed or not: [RxWriteScript2Action.java 2885-2903](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/prescript/pageUtil/RxWriteScript2Action.java#L2885-L2903).

## Acceptance criteria
- [ ] After "Save" and after "Save And Print" the page says that the prescription is saved, in a way a screen reader also announces.
- [ ] A card that stays after printing is marked as saved. The mark goes away when a field is changed.
- [ ] Saving an unchanged saved card does not write a second prescription. "Save" says that it is already saved, and "Save And Print" opens the same prescription again.
- [ ] Unchanged: a corrected card is stored as a new prescription and replaces the first one (#5005), and "Create New Rx" clears the cards.
- [ ] `scripts/rx-double-save-playwright-checks.js` closes the print window, saves again without a change and still finds one prescription.

## Context
- Checked on: `release/2026.08` at `32c5f4f151`, installed from its Debian packages on Ubuntu 26.04 with synthetic data.
- Also on `develop` at `01eeb01d95`: yes, the same in the page; the server lines moved.
- Related: the ticket [output-07](output-07.md) ("When the print window does not load, no message appears, and a second press saves a second prescription") covers the case that the window fails. #5005 (closed; corrected cards replace the first prescription).
- The planned separate prescribing module (CARLOS Rx) must not copy this: signing gives the prescription a number and a visible "saved" state, and the same draft can be signed only once.
