# Rx: nothing on the page says that interaction warnings are switched off or reduced, so an empty card looks clear

> **Draft, not filed.** Priority: high. For: `carlos-emr/carlos`. Group: [repair 2](README.md#repair-2). Text checked by a second reader.

## What happens
The "Rx Interaction Warning Level" can be set for the whole clinic, by each prescriber, and for one patient in the master record; the patient's setting counts before the others. With "None" no interaction is shown, with "High" only major ones. That is intended. But the Rx page does not mention it. A card without a warning looks the same whether it was checked and is clear, whether a moderate interaction was left out, or whether nothing was checked at all. A prescriber cannot know that a colleague set "None" in this patient's record.

The page is just as silent while a check is still running. That is normally over in a fraction of a second, but it can take up to 30 seconds when the drug service is slow.

The allergy check on the same page does say so: "Checking allergies…", "Allergy checking is disabled. Review the patient's allergies before prescribing."

## Steps to reproduce
1. On a synthetic test patient's Rx page choose `TARO-WARFARIN 5MG` and `IBUPROFEN 400MG`. Both cards show "Moderate interaction". Press "Reset".
2. In the patient's master record set "Rx Interaction Warning Level" to "High". Open Rx again and choose the same two drugs.
3. Repeat with "None". Set the level back to "Not Specified" at the end.

## Expected
In steps 2 and 3 the warning is left out, and the page says that and why: for example "Only major interactions are shown (patient's setting)" or "Interaction warnings are switched off for this patient".

## Actual
In both steps the cards are empty and the page has no word about interactions. The answers of the server know better: `{"status":"checked","level":3,"warnings":[],"unchecked":[]}` for "High" and `{"status":"off","level":4,"warnings":[],"unchecked":[]}` for "None".

## Cause
The server reports the level and the state `off`:
https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/prescript/util/RxInteractionWarningService.java#L195-L198

The page clears its message for both and does not read the level:
https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/share/javascript/rx-interaction-warnings.js#L88-L93

"off" and "pending" are only written into an attribute that nobody sees:
https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/share/javascript/rx-interaction-warnings.js#L58-L61
https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/share/javascript/rx-interaction-warnings.js#L161-L168

The allergy script has a line for each state:
https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/share/javascript/allergy-alerts.js#L15-L23

## Acceptance criteria
- [ ] With "None", and while at least one card is open, the page says that interaction warnings are switched off, and whether the clinic, the prescriber's own preferences or the patient's record says so.
- [ ] With "Medium" or "High" the page says which interactions are left out.
- [ ] When a check runs longer than about a second, the page says that it is still running.
- [ ] Unchanged: "None" still shows no warnings, and "High" only major ones.
- [ ] Unchanged: with "Not Specified" or "Low" a card without interactions shows nothing extra, and the lines "Drug interaction check unavailable", "Interactions not checked" and the limit message stay as they are.
- [ ] `scripts/rx-interaction-warnings.test.js` checks the visible text for "off", for a reduced level and for a running check (today it checks the attribute); `scripts/rx-interaction-warnings-playwright-checks.js` reads the text with the levels it already sets.

## Context
- Checked on: `release/2026.08` at `32c5f4f151`, installed from its Debian packages on Ubuntu 26.04 with synthetic data, with the patient's setting. The clinic and prescriber settings were read in the code.
- Also on `develop` at `01eeb01d95`: yes, the same lines, read in the code.
- Related: #4506 and #4707 (brought the warnings and the levels back), #7125 (checks that fail without a notice).
- The planned separate prescribing module (CARLOS Rx) must not copy this: every check has a visible state, and "switched off" or "not finished" never looks like "nothing found".
