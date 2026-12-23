# Rx: a drug from an outside prescriber shows no mark when it is stopped or expired

> **Draft, not filed.** Priority: medium. For: `carlos-emr/carlos`. Group: no repair of its own: any time, or together with a change nearby. Text checked by a second reader.

## What happens
The medication list tells the state of a drug by colour and type style only: bold for current, grey for expired, crossed out for stopped, orange for ending soon, purple for an outside prescriber. Purple replaces all other marks. In the view "All" a stopped drug of an outside prescriber looks like an outside drug that the patient still takes. The box in the legacy chart has the same fault for an outside drug that has run out.

## Steps to reproduce
1. In Rx, prescribe two drugs for a FAKE patient. Under "more" on each card tick "Prescribed by Outside Provider" and enter a FAKE name. Save.
2. Stop one of them with "Discon". Choose the view "All" and compare the two rows.
3. Add a third outside drug, "x 7 days" with a start date some weeks ago. Look at the "Medications" box of the legacy chart.

## Expected
Each row says its state: current, stopped, ended, ending soon, from outside. One mark does not hide another.

## Actual
- Both rows are purple and not crossed out. The only hint is a word in the column of "Discon".
- The outside drug that has run out looks like a current outside drug, in Rx and in the legacy chart. A drug of the clinic is grey then.
- For 24 hours after a stop, a drug of the clinic is crossed out and orange, as if it would run out soon. Later it is grey.
- A long-term drug with 3 days left has no mark, while the legend says that orange means "will expire within the reference range".
- The seven entries of the legend look like links and do nothing.

## Cause
- For an outside drug the other marks are thrown away, in the list and in the chart box: [`ListDrugs.jsp:509-512`](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/ListDrugs.jsp#L509-L512), [`EctDisplayRx2Action.java:196-199`](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/encounter/pageUtil/EctDisplayRx2Action.java#L196-L199).
- "Ending soon" does not ask whether the drug was stopped, and leaves long-term drugs out: [`ListDrugs.jsp:480-482`](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/ListDrugs.jsp#L480-L482). For a stopped drug the end date is the moment of the stop, and it counts as current for 24 more hours: [`Drug.java:680-683`](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/commn/model/Drug.java#L680-L683), [`Drug.java:1311-1327`](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/commn/model/Drug.java#L1311-L1327).
- The marks are colours only, two of them hard to read. Orange on white has a contrast of 1.97 to 1 and grey 3.95 to 1; 4.5 to 1 is the usual minimum: [`searchDrug3.css:177-208`](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/css/searchDrug3.css#L177-L208).
- The legend is made of links without a target: [`SearchDrug3.jsp:1174-1184`](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/SearchDrug3.jsp#L1174-L1184).

## Acceptance criteria
- [ ] Each row shows its state in words, for example "Stopped", "Ended", "Ends in 3 days", "Long-term", "Outside". Several can stand together. ChartSpace already has such tags.
- [ ] A stopped, replaced or deleted drug never carries "ends soon".
- [ ] A long-term drug near the end of its supply is marked, or the legend says that it is not.
- [ ] Marks can be read in black and white and reach a contrast of 4.5 to 1. The legend is plain text.
- [ ] Unit tests for both colour methods cover outside with stopped, outside with expired, and stopped with days left. `scripts/rx-profile-legend-playwright-checks.js` reads the words.

## Context
- Checked on: `release/2026.08` at `32c5f4f151`, installed from its Debian packages on Ubuntu 26.04 with synthetic data. Some dates were set in the database.
- Also on `develop` at `01eeb01d95`: yes, the same code.
- Related: none found.
- The planned separate prescribing module (CARLOS Rx) must not copy this: every state is a short word beside the drug, and one state never hides another.
