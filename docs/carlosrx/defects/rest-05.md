# Rx: Changing the dose of a favourite leaves its printed directions and its quantity unchanged

> **Draft, not filed.** Priority: high. For: `carlos-emr/carlos`. Group: [repair 14](README.md#repair-14). Text checked by a second reader.

## What happens
In the favourites editor the dose ("Take: 1 to 1"), the frequency and the duration are separate from the text of the directions. When a prescriber changes "Take" from 1 to 2, the page says "Changes saved!", but prescriptions made from the favourite still print "Take 1 tab PO BID". The record and the QR code on the same paper say 2 tablets. When dose and text are both changed, the quantity stays as it was: the paper asks for 2 tablets twice a day for 30 days, with 60 tablets. Nothing warns.

## Steps to reproduce
1. In Rx, add `METFORMIN 500MG` for a FAKE patient with "Take 1 tab PO BID x 30 days". The quantity is 60. Press "F" and name it "FAKE dose test".
2. In the favourites editor ("edit" in the left column) change both "Take" boxes from 1 to 2 and press "Save Changes".
3. Choose the favourite in Rx, then save and print.
4. Change the text of the favourite to "Take 2 tabs PO BID x 30 days" too, and print again.

## Expected
Dose, frequency, duration, quantity and text of a favourite say the same. If they do not, the editor names the difference and does not save it silently.

## Actual
| After | Card | Stored | Paper |
| --- | --- | --- | --- |
| step 1 | "Take 1 tab PO BID x 30 days", 1 to 1 | 1 tablet, 30 days | 1 tablet, Qty:60 |
| step 3 | "Take 1 tab PO BID x 30 days", 2 to 2 | 2 tablets, 15 days | 1 tablet, Qty:60 |
| step 4 | "Take 2 tabs PO BID x 30 days", 2 to 2 | 2 tablets, 15 days | 2 tablets, Qty:60 |

So after step 3 the stored end date is 15 days too early for the printed text. The directions of step 4, typed on a card, give quantity 120.

## Cause
- Before the editor saves, only the quantity and the repeats are compared with the text. Dose, frequency and duration are not: [RxUpdateFavorite2Action.java 201-212](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/prescript/pageUtil/RxUpdateFavorite2Action.java#L201-L212), [RxUpdateFavorite2Action.java 144-146](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/prescript/pageUtil/RxUpdateFavorite2Action.java#L144-L146).
- A card made from a favourite takes over the stored text and is marked as "directions already read": [RxPrescriptionData.java 326](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/prescript/data/RxPrescriptionData.java#L326), [RxPrescriptionData.java 1017-1018](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/prescript/data/RxPrescriptionData.java#L1017-L1018).
- The page then does not read the text again, and does not work out the quantity: [SearchDrug3.jsp 1992-1996](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/SearchDrug3.jsp#L1992-L1996).

## Acceptance criteria
- [ ] A changed dose, frequency or duration that contradicts the text is not saved silently. The editor names the parts that differ and lets the person correct either side.
- [ ] After a change of dose, frequency or duration, the editor shows the quantity that belongs to it, or says that the stored quantity covers fewer or more days.
- [ ] A contradiction that is already stored is shown on the card when the favourite is used.
- [ ] Unchanged: a favourite whose text gives no dose ("Apply as directed") can be saved, and a text that contradicts quantity or repeats is refused.
- [ ] `RxFavoriteWriteUnitTest` covers a dose that contradicts the text, and `scripts/rx-favorites-choose-drug-playwright-checks.js` changes the dose, uses the favourite and compares card, stored row and paper.

## Context
- Checked on: `release/2026.08` at `32c5f4f151`, installed from its Debian packages on Ubuntu 26.04 with synthetic data.
- Also on `develop` at `01eeb01d95`: yes, the same code.
- Related: #7327 (open pull request for the directions reader; it does not change the favourites editor), and the ticket [card-08](card-08.md) ("Changing BID to TID on the line below the directions changes the record, but not the printed directions") (the same contradiction on a card).
- The planned separate prescribing module (CARLOS Rx) must not copy this: the text, the dose fields and the quantity are one value with one check, which runs when a favourite is edited and again when it is used.
