# Rx: a drug that was stopped comes back without a question through ReRx, a favourite or another maker's product

> **Draft, not filed.** Priority: high. For: `carlos-emr/carlos`. Group: [repair 6](README.md#repair-6). Text checked by a second reader.

## What happens
When a prescriber adds a drug that this patient has stopped before, the Rx page asks: "This drug was discontinued on ... because of ... are you sure you want to continue it?" This question is only prepared for two ways of adding a drug: a pick from the drug search and "Represcribe" on the drug's history page. It is missing for these:

- ticking "ReRx" in the medication list and pressing "Stage Medication",
- a favourite,
- the same drug and strength from another maker, or another strength, picked from the drug search.

So a drug stopped because of an adverse reaction can be prescribed again without any hint. The default view "Current" does not list stopped drugs either. When the question does appear, it shows an internal code (`adverseReaction`) and leaves out the comment that was written when the drug was stopped.

## Steps to reproduce
1. On a synthetic test patient's Rx page prescribe and save `RAMIPRIL 10MG`.
2. Press "Discon" beside it, choose the reason "Adverse reaction", enter the comment `FAKE angioedema, do not give again`, and press "Discontinue".
3. Search for `RAMIPRIL 10MG` and choose it: the question appears. Add this card to your favourites ("F" on the card), then press "Reset".
4. Click the new favourite. Press "Reset".
5. Choose `AURO-RAMIPRIL 10MG`, press "Reset", choose `RAMIPRIL 5MG`, press "Reset".
6. Open the list view "All", tick "ReRx" beside the stopped ramipril and press "Stage Medication".

## Expected
Every way of adding a stopped drug asks the same question. It gives the reason in the words of the Discontinue box ("Adverse reaction") and the comment.

## Actual
- Step 3: "This drug was discontinued on 2026/12/23 because of adverseReaction are you sure you want to continue it?"
- Steps 4 to 6: the card appears without a question, and it can be saved.

## Cause
The flag for the question is set for the pick from the search and for a single renewal:
https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/prescript/pageUtil/RxWriteScript2Action.java#L1261-L1264
https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/prescript/pageUtil/RxRePrescribe2Action.java#L588-L596

It is not set by "Stage Medication" and by a favourite:
https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/prescript/pageUtil/RxRePrescribe2Action.java#L867-L880
https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/prescript/pageUtil/RxUseFavorite2Action.java#L176-L193

When both rows have a DIN, only the same DIN counts as the same drug:
https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/prescript/util/RxUtil.java#L4734-L4739

The question uses the internal code of the reason, not its label. The comment is only kept in the chart note of the stop:
https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/prescribe.jsp#L843-L854

## Acceptance criteria
- [ ] "Stage Medication" and favourites ask as the drug search does, also when several drugs are added at once; each question names its drug.
- [ ] The same ingredient in the same strength and form from another maker asks too.
- [ ] Decide whether another strength should ask as well, for example only when the reason was an adverse reaction or an allergy. After "Dose change" a new strength is expected.
- [ ] The question shows the reason in words and the comment.
- [ ] Unchanged: "Cancel" removes the card; a drug that was only replaced by a renewal, deleted, or prescribed again since then does not ask.
- [ ] `RxRePrescribe2ActionUnitTest` covers `represcribeMultiple`, a test covers `RxUseFavorite2Action`, and a browser check repeats steps 1 to 6.

## Context
- Checked on: `release/2026.08` at `32c5f4f151`, installed from its Debian packages on Ubuntu 26.04 with synthetic data. "Represcribe Long Term Meds" is not affected: it left the stopped drug out.
- Also on `develop` at `01eeb01d95`: yes, read in the code (in `RxWriteScript2Action` the lines are 1273 to 1276 there, the others are the same).
- Related: #6487 (closed; the question had been lost for free-text reasons), #6915 (other faults of the same ways to add a drug).
- The planned separate prescribing module (CARLOS Rx) must not copy this: one place decides whether a drug was stopped before, and every way of adding a drug goes through it.
