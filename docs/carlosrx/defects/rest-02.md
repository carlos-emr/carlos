# Rx: Pressing "Save All Preferences" once sets the default prescription quantity to 0

> **Draft, not filed.** Priority: high. For: `carlos-emr/carlos`. Group: [repair 14](README.md#repair-14). Text checked by a second reader.

## What happens
A new prescription starts with the quantity 30 when its directions give no amount. After a prescriber opens Preferences and presses "Save All Preferences" without changing anything, new prescriptions start with the quantity 0, and nothing says so. "Take 1 tab PO daily" is then saved and printed as "Qty:0 Repeats:0" instead of 30 tablets for 30 days, and its end date is the day it starts. The pharmacy cannot fill it without a call, and from the next day the drug no longer counts as current unless Long Term is "Yes".

## Steps to reproduce
Use a FAKE patient who never had these drugs, because a new card copies the last prescription of the same drug.
1. Log in as a prescriber who has never saved Preferences. In Rx, add `RAMIPRIL 5MG` with "Take 1 cap PO daily" and save. Quantity 30, Duration 30 D.
2. On the schedule, press the icon "Edit your personal setting". The box "Default Rx Quantity" is empty.
3. Change nothing and press "Save All Preferences".
4. Open Rx again, add `ATORVASTATIN 40MG` with "Take 1 tab PO daily", then save and print.

## Expected
An empty box means "no own default", so the quantity stays 30. Saving Preferences unchanged changes nothing in Rx.

## Actual
| Directions | Before step 3 | After step 3 |
| --- | --- | --- |
| "Take 1 tab PO daily" | quantity 30, 30 days, ends 30 days later | quantity 0, 0 days, ends the same day |
| "Apply to affected area BID" (cream) | quantity 30 | quantity 0 |
| "Take 1 tab PO BID x 30 days" | quantity 60 | quantity 60 |

"Save" asks nothing, and the paper says "Qty:0 Repeats:0". After the setting has been put right, a new card of the same drug still starts with 0, because it copies the stored prescription. With "45" in the box the card starts at 45.

## Cause
- The page shows an empty box when nothing is stored, and always sends it: [providerpreference.jsp 161-165](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/provider/providerpreference.jsp#L161-L165), [providerpreference.jsp 846-848](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/provider/providerpreference.jsp#L846-L848).
- The save stores the empty text as a setting: [ProviderPropertyAction.java 181](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/provider/web/ProviderPropertyAction.java#L181), [ProviderPropertyAction.java 292-303](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/provider/web/ProviderPropertyAction.java#L292-L303).
- Rx falls back to 30 only when no row exists. An empty row counts as a setting: [RxWriteScript2Action.java 746-748](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/prescript/pageUtil/RxWriteScript2Action.java#L746-L748).
- An empty quantity on a prescription becomes "0": [RxPrescriptionData.java 1872-1873](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/prescript/data/RxPrescriptionData.java#L1872-L1873).
- The same box can show a number that Rx never uses (read in the code, not run): when the setting is empty, the page falls back to the older name `rxDefaultQuantityProperty`, but Rx reads only `rx_default_quantity`.

## Acceptance criteria
- [ ] After "Save All Preferences" with an empty box, a new card starts with the same quantity as before the save.
- [ ] Accounts that already hold an empty setting get 30 again without an action of the prescriber.
- [ ] Clearing the box after "45" was saved brings the 30 back.
- [ ] The box shows the value that Rx uses, or nothing.
- [ ] Unchanged: a number ("45") and a length ("7 days") in the box work as today, and directions with a full amount set their own quantity.
- [ ] `RxWriteScript2ActionCreateNewRxUnitTest` covers an empty setting, and `scripts/gap-provider-preferences-save-all-playwright-checks.js`, which saves "28" today, also saves an empty box and checks the quantity of a new card.

## Context
- Checked on: `release/2026.08` at `32c5f4f151`, installed from its Debian packages on Ubuntu 26.04 with synthetic data.
- Also on `develop` at `01eeb01d95`: yes, the same code (in `RxWriteScript2Action` twelve lines lower).
- Related: #6915 (`BUG-D05-06`: the same default is shared by everybody on the server), and the tickets [card-12](card-12.md) ("An emptied quantity is saved and printed as 'Qty:0', and a negative one as 'Qty:-5'") and [card-02](card-02.md) ("A prescription without a readable length ends the day it starts, so interaction warnings stop the next day").
- The planned separate prescribing module (CARLOS Rx) must not copy this: an empty setting means "not set", and a prescription without an amount has an empty quantity that must be answered before it can be saved.
