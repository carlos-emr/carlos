# Rx: a current medication without a drug code is left out of the interaction check, and the card does not say so

> **Draft, not filed.** Priority: high. For: `carlos-emr/carlos`. Group: [repair 2](README.md#repair-2). Text checked by a second reader.

## What happens
On the Rx page every new card is compared with the patient's current medications. This works with drug codes (ATC codes). A custom drug never has one, and an imported medication may come without one. When such a drug is the new card, the page says "Interactions not checked" on it. When it is a current medication, the server drops it from the comparison and still reports a complete check. The prescriber sees a card without a warning and cannot know that one of the patient's medications was not compared.

The page does say once, when a custom drug is created, that interaction information is lost for it. That does not help the next prescriber, weeks later.

## Steps to reproduce
1. On a synthetic test patient's Rx page type `FAKE APO-WARFARIN 5MG`, press "CustomDrug" and confirm. Enter `Take 1 tab PO daily x 30 days` and press "Save".
2. Choose `IBUPROFEN 400MG` and read the card.
3. Press "Reset", choose `TARO-WARFARIN 5MG`, enter the same directions and save it, so that the patient has both.
4. Choose `IBUPROFEN 400MG` again and read the card.

## Expected
In steps 2 and 4 the page says that one current medication, `FAKE APO-WARFARIN 5MG`, could not be compared, as it does for a new card without a code.

## Actual
- Step 2: the card shows nothing. The check answers `{"status":"checked","level":0,"warnings":[],"unchecked":[]}`.
- Step 4: "Moderate interaction: WARFARIN", which comes from the catalogue product, and nothing about the custom drug; `unchecked` is empty again.

## Cause
The current medications are filtered to those with a valid code, and nobody counts the ones that were dropped:
https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/prescript/pageUtil/RxInteractionWarnings2Action.java#L113-L124

The list `unchecked` is filled from the new cards only:
https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/prescript/util/RxInteractionWarningService.java#L199-L214

## Acceptance criteria
- [ ] The answer names the current medications that could not be compared, and the page shows them once, near the cards, while at least one card is open.
- [ ] The text can be told apart from "nothing found" and from "Drug interaction check unavailable".
- [ ] Unchanged: a patient whose current medications all have a code sees exactly what is shown today, and a new card without a code keeps "Interactions not checked".
- [ ] A stopped or finished medication without a code is not listed.
- [ ] `RxInteractionWarnings2ActionUnitTest` and `RxInteractionWarningServiceUnitTest` gain a current medication without a code; `scripts/rx-interaction-warnings.test.js` checks that the page shows it.

## Context
- Checked on: `release/2026.08` at `32c5f4f151`, installed from its Debian packages on Ubuntu 26.04 with synthetic data. The imported medication was read in the code, not run.
- Also on `develop` at `01eeb01d95`: yes, the same lines in both classes, read in the code.
- Related: #4506 and #4707 (the interaction warnings), #7125 (a similar gap in the allergy check).
- The planned separate prescribing module (CARLOS Rx) must not copy this: whatever could not be compared is named on the screen, whether it is new or already on the patient's list.
