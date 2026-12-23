# Rx: Changing BID to TID on the line below the directions changes the record, but not the printed directions

> **Draft, not filed.** Priority: medium. For: `carlos-emr/carlos`. Group: [repair 5](README.md#repair-5). Text checked by a second reader.

## What happens
Below the directions a card shows what CARLOS understood: dose, route, frequency, duration, "prn". These boxes can be edited. A change there goes into the record, but not into the directions, and the quantity stays as it was. So the pharmacy reads "BID" while the chart says three times a day, and nothing warns that the two now disagree. The same happens when "prn" is struck out: the printed text still says PRN.

## Steps to reproduce
1. In Rx for a FAKE patient, add `RAMIPRIL 10MG` with "Take 1 cap PO BID x 30 days". The quantity becomes 60.
2. On the line below, change "Frequency" from `BID` to `TID` and leave the box.
3. Press "Save And Print" and read the paper. Then click the drug in the medication list and, on the page that opens, the text in the last column. This window shows the stored record.
4. For a second case, write "Take 1 tab PO Q6H PRN x 5 days", click "prn" on that line so that it is struck out, and save.

## Expected
Directions, quantity and record always say the same, or the card shows clearly that they differ before it can be saved.

## Actual
- Directions, paper and PDF say BID with quantity 60. The record says TID, 60 for 30 days: its window shows "BID" in "Rx Text" and "Frequency: TID" below it. For prescribers who print QR codes, the code says TID beside the printed BID.
- In the second case the paper still says PRN, and the PRN field of the record says no.
- No message in either case. If the directions themselves are changed instead, everything follows (TID, quantity 90).

## Cause
- A change on this line sets only the one field: [RxWriteScript2Action.java 1597-1603](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/prescript/pageUtil/RxWriteScript2Action.java#L1597-L1603), [RxWriteScript2Action.java 1668-1672](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/prescript/pageUtil/RxWriteScript2Action.java#L1668-L1672). Only the duration may be worked out again, never the quantity or the text: [RxWriteScript2Action.java 1673-1681](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/prescript/pageUtil/RxWriteScript2Action.java#L1673-L1681).
- What prints is built from the directions text: [RxWriteScript2Action.java 2118-2128](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/prescript/pageUtil/RxWriteScript2Action.java#L2118-L2128).

## Acceptance criteria
- [ ] After a change of dose, method, route, frequency, duration or "prn" on that line, either the directions follow, or the card says next to the box that the directions say something else, and Save asks before it goes on.
- [ ] The quantity is worked out again for the new schedule, or is marked as no longer matching. A quantity typed by the prescriber is not replaced without a message.
- [ ] Paper, PDF, QR code and record of one prescription agree.
- [ ] Unchanged: editing the directions fills in the line as today, and a value that is typed again unchanged does nothing.
- [ ] `scripts/rx-inline-dose-playwright-checks.js` changes BID to TID and strikes out "prn", then compares the preview with the stored drug.

## Context
- Checked on: `release/2026.08` at `32c5f4f151`, installed from its Debian packages on Ubuntu 26.04 with synthetic data.
- Also on `develop` at `01eeb01d95`: yes, the same behaviour in the code; the lines moved.
- Related: #7327 (open pull request for reading directions) does not change this.
- The planned separate prescribing module (CARLOS Rx) must not copy this: there is one source for the directions, everything else is worked out from it, and a difference is shown before signing.
