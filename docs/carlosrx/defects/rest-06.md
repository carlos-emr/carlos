# Rx: A favourite or custom drug that is already on a card is ignored without a message

> **Draft, not filed.** Priority: medium. For: `carlos-emr/carlos`. Group: no repair of its own: any time, or together with a change nearby. Text checked by a second reader.

## What happens
Prescribers keep several favourites of one drug, for example a starting dose and a later dose. When a card for this drug is open, choosing the second favourite does nothing: no card and no message. The prescriber can believe that both are on the prescription, or that the program hangs. A custom drug entered twice with the same name behaves the same way. The drug name search does say "That prescription is already staged." in this case.

## Steps to reproduce
1. In Rx, make two favourites of `METFORMIN 500MG`: "FAKE met once" with "Take 1 tab PO daily x 30 days", and "FAKE met twice" with "Take 2 tabs PO BID x 90 days". Press "Reset".
2. Choose "FAKE met once". A card appears.
3. Choose "FAKE met twice".
4. Press "Reset", type "FAKE cream mix", press "CustomDrug", confirm, and do the same again.

## Expected
Every press leads to a card or to a visible message.

## Actual
Step 3 leaves one card and shows no message. The server answers with success (200) and a page without a card. The second press in step 4 does the same. A favourite of another drug does get its own card.

## Cause
- The favourite is added only when no open card has the same brand name. Otherwise the answer is empty, and no notice is set: [RxUseFavorite2Action.java 185-193](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/prescript/pageUtil/RxUseFavorite2Action.java#L185-L193). The directions are not part of the comparison: [RxUtil.java 4828](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/prescript/util/RxUtil.java#L4828).
- A custom drug takes a similar path without a notice: [RxWriteScript2Action.java 955-959](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/prescript/pageUtil/RxWriteScript2Action.java#L955-L959).
- The drug name search sets the notice, and the page can show it for every route: [RxWriteScript2Action.java 1243-1250](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/prescript/pageUtil/RxWriteScript2Action.java#L1243-L1250), [prescribe.jsp 875-881](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/prescribe.jsp#L875-L881).

## Acceptance criteria
- [ ] Choosing a favourite, or entering a custom drug, always gives a new card or a message that names the card that is already open.
- [ ] Two favourites of the same product with different directions can be used on one prescription, or the message says how to do it (for a dose that changes after some weeks, for example).
- [ ] Unchanged: a double click on one favourite gives one card.
- [ ] Unchanged: the refusals for another provider's favourite, a deleted favourite and an invalid number (`RxFavoriteWriteUnitTest`, `RxFavoriteFailureUnitTest`).
- [ ] `RxFavoriteWriteUnitTest` uses two favourites of one brand with different directions, and `scripts/rx-favorites-choose-drug-playwright-checks.js` sees a card or the message.

## Context
- Checked on: `release/2026.08` at `32c5f4f151`, installed from its Debian packages on Ubuntu 26.04 with synthetic data.
- Also on `develop` at `01eeb01d95`: yes, the same lines in `RxUseFavorite2Action`, `RxUtil` and `prescribe.jsp`; twelve lines lower in `RxWriteScript2Action`.
- Related: #6915 (`W3B-D05-01`) and #7411 want one rule for "the same card" at these places, because today a card can be stored but not drawn, and Save is then refused. By the rule that stays (`isSameCard`), two favourites of one product are still one card, so the message asked for here is needed as well.
- The planned separate prescribing module (CARLOS Rx) must not copy this: every way to add a drug uses one service that answers with the new card or with a reason, and the page always shows that answer.
