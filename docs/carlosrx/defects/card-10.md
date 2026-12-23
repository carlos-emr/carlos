# Rx: An unclear taper is refused at Save, but after a reload it saves with no dose, no length and quantity 30

> **Draft, not filed.** Priority: medium. For: `carlos-emr/carlos`. Group: [repair 5](README.md#repair-5). Text checked by a second reader.

## What happens
With "Take 1 tab PO BID x 7 days then taper as directed" the card asks for the dose, frequency and duration of every step, and "Save" is refused. That question exists only in the open page. After a reload, after "Add to Favorites" on another card, or after closing and opening Rx, it is gone. The same card is then saved without any question, with no dose, no length, the start day as its end and the default quantity 30. A prescriber who means exactly these words is not told how to keep them.

## Steps to reproduce
1. In Rx for a FAKE patient, add `METFORMIN 500MG` with "Take 1 tab PO BID x 7 days then taper as directed".
2. Press "Save".
3. Close Rx, open it again for the same patient, and press "Save".
4. For a second case, add `RAMIPRIL 10MG`, type `60 tablets` as the quantity first, then the same directions, and press "Save".

## Expected
The card asks until the directions are changed or confirmed, on every path. They are never stored half read without a word.

## Actual
- Step 2: refused. "Write the dose, frequency and duration for every dosing step before calculating the quantity." The text speaks of the quantity, not of saving, and does not say how to confirm the directions as they are.
- Step 3: saved. The card shows no question. Stored: dose 0, no frequency, no length, end date = start date, quantity 30.
- Step 4: saved without any question. Stored is only the first step: 1 tablet BID for 7 days, end date after 7 days.

## Cause
- The question is made while the directions are read. A quantity that already has a unit skips it: [RxUtil.java 2105-2116](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/prescript/util/RxUtil.java#L2105-L2116).
- The page keeps the question in its own memory and blocks Save there: [SearchDrug3.jsp 3181](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/SearchDrug3.jsp#L3181), [SearchDrug3.jsp 1759-1764](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/SearchDrug3.jsp#L1759-L1764).
- A card that is drawn again is not read again, and it does not print the question, although the server still has it with the draft: [SearchDrug3.jsp 1992-1996](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/SearchDrug3.jsp#L1992-L1996).
- At Save the server repeats only the checks for unclear frequencies and for eye directions: [RxWriteScript2Action.java 2116-2117](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/prescript/pageUtil/RxWriteScript2Action.java#L2116-L2117), [RxUtil.java 1998-2004](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/prescript/util/RxUtil.java#L1998-L2004). "Add to Favorites" on the same card already refuses when a question is open: [RxAddFavorite2Action.java 250-254](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/prescript/pageUtil/RxAddFavorite2Action.java#L250-L254).

## Acceptance criteria
- [ ] The question is shown again on a card after a reload, after "Add to Favorites" on another card, and after closing and opening Rx.
- [ ] The server refuses to save a card with an open question, whatever the page sends.
- [ ] When the quantity was typed with a unit, the card says that only the first step was read, and the end is not taken from the first step alone.
- [ ] The prescriber can confirm directions that are meant as written. The quantity then has to be entered by hand, and the end is stored as unknown.
- [ ] Unchanged: a taper with every step written out is added up as today, and the questions about eye directions still stop Save.
- [ ] `RxWriteScript2ActionCardCorrectionUnitTest` saves a draft with an open question and expects a refusal. `scripts/rx-card-input-validation-playwright-checks.js` reloads the page between the question and Save.

## Context
- Checked on: `release/2026.08` at `32c5f4f151`, installed from its Debian packages on Ubuntu 26.04 with synthetic data.
- Also on `develop` at `01eeb01d95`: yes, the same in the page and in the reader; the server lines moved.
- Related: #7327 (open pull request with the new reader of directions) keeps this gap. The messages about forbidden abbreviations, where a clinic has switched them on, are lost in the same way. (Both read in the code, not run.)
- The planned separate prescribing module (CARLOS Rx) must not copy this: an open question belongs to the stored draft, is shown on every drawing of the card, and is checked by the server at signing.
