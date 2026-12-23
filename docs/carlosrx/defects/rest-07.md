# Rx: The indication window and the drug Search window do not say which patient they belong to

> **Draft, not filed.** Priority: low. For: `carlos-emr/carlos`. Group: no repair of its own: any time, or together with a change nearby. Text checked by a second reader.

## What happens
Two windows of the prescription page open without the name of the patient: the window that files an indication for a drug, and the Search window that adds a drug to the open prescription. The indication window does not name the drug either; its title is only "Drug Reason". A prescriber who has Rx open for two patients cannot see whose chart is about to change.

## Steps to reproduce
1. Open Rx for two FAKE patients, one after the other, in two windows. The first one has a drug in the medication list.
2. For the first patient press "+" in the "Reason" column of the medication list. For the second, type a drug name and press "Search".
3. Look for a patient name in both new windows.

## Expected
Every window that changes something for a patient names this patient, and the indication window also names the drug.

## Actual
Both windows start with an empty line where the allergies page shows name, sex and age ("FAKE-Boyer, FAKE-Abram sex M age 93"). Their titles are "Drug Reason" and "Drug Search Results".

## Cause
- The line at the top comes from one shared file, which prints the name only when the page passes it: [TopLinks.jsp 56-61](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/TopLinks.jsp#L56-L61). The allergies page passes it: [ShowAllergies2.jsp 536-541](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/ShowAllergies2.jsp#L536-L541).
- These two pages include the file without the name: [SelectReason.jsp 198](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/SelectReason.jsp#L198), [ChooseDrug.jsp 199](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/ChooseDrug.jsp#L199). The older full-page editor and the "View Medication" page do so too, but they print the name further down.
- The title of the indication window is fixed: [SelectReason.jsp 96](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/SelectReason.jsp#L96).

## Acceptance criteria
- [ ] The indication window and the Search window show the patient's name, sex and age in the same place as the allergies page. The name is encoded.
- [ ] The indication window also shows the name and the directions of the drug it changes, also after a save or a refusal in the same window.
- [ ] The name comes from the patient that the window is bound to, not from the patient opened last.
- [ ] Unchanged: the allergies page.
- [ ] `RxPatientLinkJspRegressionUnitTest` covers the two pages, and `scripts/rx-indication-actions-playwright-checks.js` reads the name in the window with Rx open for two patients.

## Context
- Checked on: `release/2026.08` at `32c5f4f151`, installed from its Debian packages on Ubuntu 26.04 with synthetic data.
- Also on `develop` at `01eeb01d95`: yes. `TopLinks.jsp` was rewritten there with the same rule, and both pages still pass no name.
- The planned separate prescribing module (CARLOS Rx) must not copy this: one patient bar with name, sex, age and allergies is part of every page and window, and a page without a patient does not open.
