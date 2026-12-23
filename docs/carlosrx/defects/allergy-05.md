# Rx: a patient with "No Known Drug Allergies" gets a "Not checked" allergy line on every drug card

> **Draft, not filed.** Priority: medium. For: `carlos-emr/carlos`. Group: [repair 1](README.md#repair-1). Text checked by a second reader.

## What happens
When "No Known Drug Allergies" is recorded for a patient, every drug card of that patient says "Not checked: No Known Drug Allergies Reaction: . Review this allergy before prescribing." The same happens with allergies marked as not drug related, such as pollen: each one adds its own line to every card. So a patient without drug allergies looks like an open question on every prescription. People learn to skip the line, and will also skip it on the day a real drug allergy could not be checked.

## Steps to reproduce
1. On the allergy page of a FAKE patient press "NKDA" and save.
2. Open Rx and add RAMIPRIL 10MG, METFORMIN 500MG and ATORVASTATIN 40MG. Each card shows the line above in amber.
3. For a second FAKE patient record two entries with "Custom Allergy", "FAKE POLLEN" and "FAKE GRASS", and choose "Allergy to non-drug substance" under "Non Drug Indicator". Add RAMIPRIL 10MG. The card shows two "Not checked" lines.
4. Control: for a third FAKE patient without any allergy entry add AMOXICILLIN 500MG CAPSULE. The card shows no line.

## Expected
"No known drug allergies" is an answer, not an allergy that could not be checked: no "Not checked" line. Entries marked as not drug related stay in the allergy list and give no line on each drug card. The line is kept for real drug allergies that could not be compared.

## Actual
One amber line per such entry, on every card of the patient.

## Cause
The NKDA button saves an ordinary free-text allergy with this name:
https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/ShowAllergies2.jsp#L517-L524

The check then sends every active entry to the drug service, including this one and those marked as not drug related. The service does not know these names and correctly reports them as "missing":
https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/prescript/pageUtil/RxShowAllergy2Action.java#L253-L270

and the card prints one line for each:
https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/share/javascript/allergy-alerts.js#L28-L31

## Acceptance criteria
- [ ] With only "No Known Drug Allergies" recorded, no card shows a "Not checked" line, and the check counts as complete.
- [ ] An entry marked "Allergy to non-drug substance" gives no line on the cards. It stays in the allergy list.
- [ ] Unchanged: a drug allergy whose name the drug service does not know still gives "Not checked", also when "No Known Drug Allergies" stands beside it. The same is true for an older entry that has no choice under "Non Drug Indicator".
- [ ] Unchanged: a card whose allergies were all compared without a match shows no line (`scripts/allergy-alerts.test.js`).
- [ ] The older prescription editor, which prints the same list, behaves the same.
- [ ] `RxShowAllergy2ActionTest` covers the three kinds of entry, and `scripts/allergy-rx-alert-playwright-checks.js` adds a drug after pressing "NKDA" and sees no "Not checked" line.

## Context
- Checked on: `release/2026.08` at `32c5f4f151`, installed from its Debian packages on Ubuntu 26.04 with synthetic data. The older editor was read in the code, not run.
- Also on `develop` at `01eeb01d95`: yes, the three places have the same lines there.
- Related: #6915 (umbrella; its BUG-D05-04 is about "No Known Drug Allergies" standing beside real allergies, not about this line). That Rx does not say when nothing was ever recorded is part of the ticket [allergy-07](allergy-07.md) ("Rx: the allergy list beside the medications cuts names, so two different allergies can look the same").
- The planned separate prescribing module (CARLOS Rx) must not copy this: it keeps "no known drug allergies" as a state of the patient, not as an allergy, and uses "Not checked" only for a drug allergy that could not be compared.
