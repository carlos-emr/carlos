# Rx: "days" or "weeks" in the Duration Unit box makes a prescription end the day it starts

> **Draft, not filed.** Priority: high. For: `carlos-emr/carlos`. Group: [repair 4](README.md#repair-4). Text checked by a second reader.

## What happens
Below the directions the prescriber can type a duration and its unit. The unit box takes any text, but only the single letters D, W and M are understood. With "2" and "weeks", or "30" and "days", the prescription is stored as if it lasted 0 days. No message appears. The record shows "w" or "d" as the unit, so it looks right. From the next day the drug counts as expired and is left out of the interaction check.

## Steps to reproduce
1. Open Rx for a FAKE patient and add `RAMIPRIL 10MG` with the directions "Take 1 cap PO daily". CARLOS fills in "Duration" with 30 and "Duration Unit" with D.
2. In the line below the directions, change "Duration Unit" from D to `days`. Press "Save".
3. Look at the end date of the drug.
4. Repeat with Duration `2` and Duration Unit `weeks`.
5. Add a drug with "Take 1 tab PO daily PRN". Both boxes are empty now. Type `30` in "Duration", leave the unit empty and save.

## Expected
"days", "weeks" and "months" are understood, or the box offers a fixed list. A unit that is not understood, or a missing one, is refused with a message.

## Actual
In all three cases the end date is the start date. Stored are 30 with unit "d", 2 with unit "w", and 30 without a unit. "wk" and "Months" end the same way. With `30` and D the drug ends 30 days later, with `2` and W 14 days later.

## Cause
- The box is a free text field: [prescribe.jsp 464-469](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/prescribe.jsp#L464-L469).
- Any text that is not empty is accepted, and a duration is accepted without a unit: [RxWriteScript2Action.java 1629-1649](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/prescript/pageUtil/RxWriteScript2Action.java#L1629-L1649).
- Every unit other than D, W and M counts as 0 days, and the end date becomes the start date: [RxUtil.java 711-722](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/prescript/util/RxUtil.java#L711-L722), [RxPrescriptionData.java 1641-1647](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/prescript/data/RxPrescriptionData.java#L1641-L1647).
- The database column has room for one letter, and the packaged database cuts longer text without an error: [V1__baseline_schema.sql 2853](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/database/mysql/migration/common/V1__baseline_schema.sql#L2853), [60-carlos-emr.cnf 36-44](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/debian/assets/mariadb/60-carlos-emr.cnf#L36-L44).

## Acceptance criteria
- [ ] Day, week and month in the usual spellings (D, day, days, W, wk, week, weeks, M, mo, month, months) give the right end date and are stored as D, W or M.
- [ ] A unit that is not understood, or a duration without a unit, is refused at the box with a message. The card and all its entries stay.
- [ ] Unchanged: D, W and M in upper or lower case, a length read from the directions, a length worked out from the quantity, and an as-needed order with both boxes empty.
- [ ] `RxWriteScript2ActionCardCorrectionUnitTest` asserts the end date for each spelling and the refusal. `scripts/rx-inline-dose-playwright-checks.js` types "weeks" in the box and reads the stored end date.

## Context
- Checked on: `release/2026.08` at `32c5f4f151`, installed from its Debian packages on Ubuntu 26.04 with synthetic data.
- Also on `develop` at `01eeb01d95`: yes, the same code.
- Related: the ticket [card-02](card-02.md) ("A prescription without a readable length ends the day it starts") has the same result but another cause (no length at all).
- The planned separate prescribing module (CARLOS Rx) must not copy this: the unit of a length is one of a fixed list, and a value outside the list is refused instead of counted as 0 days.
