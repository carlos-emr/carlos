# Rx: A new drug is filled in from an old prescription, even from one that was deleted or entered in error

> **Draft, not filed.** Priority: medium. For: `carlos-emr/carlos`. Group: [repair 6](README.md#repair-6). Text checked by a second reader.

## What happens
When a drug is picked from the search, the card is filled in with the directions, quantity and repeats of the last prescription that this prescriber wrote for this patient and product. That also happens when that prescription was deleted, or stopped with the reason "Entered in Error". So the very mistake that was just removed comes back on the next card. The card does not say that the text is an old one. If the old quantity and directions are not read again carefully, the same mistake is prescribed twice.

## Steps to reproduce
1. Open Rx for a FAKE patient who never had the drug. Add `RAMIPRIL 10MG` with "Take 7 caps PO every 3 hours x 5 days FAKE wrong entry", quantity 280 and repeats 4. Save.
2. Press "Discon" beside the drug, choose "Entered in Error" and press "Discontinue". For a second case, press "Del" instead.
3. Pick `RAMIPRIL 10MG` from the search again.

## Expected
The card starts with empty directions, as for a drug that was never prescribed. If a valid earlier prescription is used, the card says from which date it comes.

## Actual
Directions, quantity 280 and repeats 4 are back. After "Discon" the only message is the question whether to continue a discontinued drug; it does not say that the directions are the old ones. After "Del" there is no message at all. For another patient the same product starts with empty directions, quantity 30 and no repeats.

## Cause
- The card takes the newest stored row for the same product, patient and prescriber: [RxUtil.java 4632-4679](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/prescript/util/RxUtil.java#L4632-L4679), [RxUtil.java 4510-4516](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/prescript/util/RxUtil.java#L4510-L4516).
- None of the three queries looks at whether the row is archived, or why: [DrugDaoImpl.java 656-672](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/commn/dao/DrugDaoImpl.java#L656-L672), [DrugDaoImpl.java 683-693](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/commn/dao/DrugDaoImpl.java#L683-L693), [DrugDaoImpl.java 705-715](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/commn/dao/DrugDaoImpl.java#L705-L715).

## Acceptance criteria
- [ ] A row that was deleted, or stopped as "Entered in Error", is never used to fill in a card. The next older valid row is used, or the card starts empty.
- [ ] It is decided whether a row that was stopped for a reaction, or for lack of effect, may be used.
- [ ] A card that was filled in says so and names the date of the old prescription.
- [ ] Unchanged: a current, finished or replaced prescription of the same prescriber still fills in the card, and nothing crosses to another patient or another prescriber.
- [ ] `DrugDaoIntegrationTest` covers the three queries with a deleted, an entered-in-error, a replaced and a current row. A browser check deletes a drug, picks it again and reads the card.

## Context
- Checked on: `release/2026.08` at `32c5f4f151`, installed from its Debian packages on Ubuntu 26.04 with synthetic data.
- Also on `develop` at `01eeb01d95`: yes, the same rule; the queries stand a few lines lower.
- Related: the ticket [drugdata-07](drugdata-07.md) ("a drug that was stopped comes back without a question through ReRx, a favourite or another maker's product") covers the question whether to continue the drug. #6915 (item `BUG-D05-05`: a drug stopped as "Entered in Error" still counts as current elsewhere).
- The planned separate prescribing module (CARLOS Rx) must not copy this: a card is filled in only from a valid earlier prescription, and it always says from which one.
