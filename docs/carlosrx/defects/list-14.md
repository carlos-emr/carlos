# Rx: an unknown start date is shown and printed as the day of entry

> **Draft, not filed.** Priority: medium. For: `carlos-emr/carlos`. Group: no repair of its own: any time, or together with a change nearby. Text checked by a second reader.

## What happens
When a drug is recorded and nobody knows when it was started, the prescriber ticks "Unknown" next to the start date. The medication list then leaves the date empty, which is right. The history page of the drug, its details and the printed drug profile show the day of entry as if it were the start date. A reader takes a drug that the patient has had for years for a new one.

## Steps to reproduce
1. In Rx, pick ramipril 10 mg for a FAKE patient. Click "more" on the card, tick "Unknown" next to "Start Date" and save.
2. Look at the row in the medication list.
3. Press "Print" above the list. Then click the drug to open its history page, and click it there again for its details.

## Expected
"Unknown", or no date, in all places.

## Actual
The list has no start date and no days left. The history page shows 2026/12/23 as start date and the printed profile 2026-12-23, the day of entry. The details show the same day as "Rx Date".

## Cause
- "Unknown" stores the day of entry and a mark beside it: [`SearchDrug3.jsp:785-798`](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/SearchDrug3.jsp#L785-L798), [`RxWriteScript2Action.java:2036-2041`](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/prescript/pageUtil/RxWriteScript2Action.java#L2036-L2041).
- Only the list reads the mark: [`ListDrugs.jsp:287-301`](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/ListDrugs.jsp#L287-L301). The other pages show the stored date: [`StaticScriptBean.java:126-127`](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/rx/StaticScriptBean.java#L126-L127), [`DisplayRxRecord.jsp:234-236`](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/DisplayRxRecord.jsp#L234-L236), [`PrintDrugProfile2.jsp:216-219`](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/PrintDrugProfile2.jsp#L216-L219).
- The box in the legacy chart has the same fault when its own setting "show start date" is on (read in the code, not run): [`EctDisplayRx2Action.java:143-147`](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/encounter/pageUtil/EctDisplayRx2Action.java#L143-L147).

## Acceptance criteria
- [ ] The history page, the details, the printed profile and the box in the chart say that the start date is unknown.
- [ ] An end date that was counted from the day of entry is not shown there as if it were known.
- [ ] Unchanged: the list leaves the start date and the days left empty, the drug still counts as current, and dates known to the month or the year are shown that way.
- [ ] `scripts/rx-partial-dates-playwright-checks.js` gets a drug with an unknown start date. `StaticScriptBeanClinicalSafetyUnitTest` covers the history page.

## Context
- Checked on: `release/2026.08` at `32c5f4f151`, installed from its Debian packages on Ubuntu 26.04 with synthetic data.
- Also on `develop` at `01eeb01d95`: yes, the same code.
- Related: none found.
- The planned separate prescribing module (CARLOS Rx) must not copy this: an unknown date is stored as unknown and shown as "Unknown" on every screen and on paper.
