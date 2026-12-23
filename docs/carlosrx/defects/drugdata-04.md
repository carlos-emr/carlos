# Rx: Save does not wait for the allergy and interaction checks, so a warning that comes late is not seen

> **Draft, not filed.** Priority: high. For: `carlos-emr/carlos`. Group: [repair 2](README.md#repair-2). Text checked by a second reader.

## What happens
When a drug is added on the Rx page, the page asks for allergies and for interactions. The answers normally arrive within a fraction of a second, but they can take up to 30 seconds when the drug service is slow. Neither "Save" nor "Save And Print" looks whether an answer is still missing. A prescription saved while its card still says "Checking allergies…" is stored at once. A warning that arrives after that does not reach the prescriber: after "Save" the card is gone, and after "Save And Print" the warning is drawn on the card behind the print window.

## Steps to reproduce
1. Use a synthetic test patient with a recorded allergy to penicillins.
2. Delay the answers of `/rx/showAllergy` and `/rx/interactionWarnings` by a few seconds, for example with a Playwright `page.route` handler that waits before `route.continue()`.
3. On the Rx page choose `AMOXICILLIN 500MG`, enter `Take 1 cap PO TID x 7 days`, and press "Save" while the card says "Checking allergies…".
4. Repeat with "Save And Print" and close the print window after the answers have arrived.
5. For comparison, repeat without the delay and wait for the answer before you save.

## Expected
A warning is shown before the prescription is stored. Save waits for a check that is still running, or says so and lets the prescriber decide.

## Actual
- Step 3: the prescription is stored in about 0.2 seconds, without a question. The card disappears and the penicillin warning is never shown.
- Step 4: stored and shown for printing. The line "Allergy: PENICILLINS Reaction: ..." appears later on the card, covered by the print window.
- Step 5: the red allergy line is on the card before Save is pressed.

## Cause
Both save functions check the cards and the dates, but not the state of the two checks:
https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/SearchDrug3.jsp#L3634-L3648
https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/SearchDrug3.jsp#L3673-L3687

The state is known to the page. The interaction script marks a running check as "pending", and the allergy script writes its own line:
https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/share/javascript/rx-interaction-warnings.js#L141-L146
https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/share/javascript/allergy-alerts.js#L15-L18

The 30 seconds are the time limit of the client that calls the drug service:
https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/prescript/util/SimpleXmlRpcClient.java#L107-L113

## Acceptance criteria
- [ ] "Save" and "Save And Print" do not store a prescription while the allergy or interaction check of one of its cards is running. They wait for the answer and then go on by themselves when it brings nothing.
- [ ] When the answer brings a warning, it is shown before anything is stored, and the prescriber can go on.
- [ ] When no answer comes within a few seconds, the page says so and the prescriber can go on.
- [ ] Unchanged: a warning or a failed check that the page already shows adds no question to Save, as today; the same goes for a patient without allergies and for interaction warnings that are switched off.
- [ ] `scripts/allergy-rx-alert-playwright-checks.js` and `scripts/rx-interaction-warnings-playwright-checks.js` each gain a case that holds the answer back, presses Save, and finds no stored prescription until the answer is there.

## Context
- Checked on: `release/2026.08` at `32c5f4f151`, installed from its Debian packages on Ubuntu 26.04 with synthetic data. Without the delay the answers took between 0.08 and 0.18 seconds there.
- Also on `develop` at `01eeb01d95`: yes, the same lines, read in the code.
- Related: #4506 and #4707 (the interaction warnings), #7125 (checks that fail without a notice).
- The planned separate prescribing module (CARLOS Rx) must not copy this: a prescription cannot be signed while one of its safety checks is still running.
