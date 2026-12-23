# Rx: the weight and creatinine links on the kidney dosing panel open a window with no fields

> **Draft, not filed.** Priority: medium. For: `carlos-emr/carlos`. Group: [repair 16](README.md#repair-16). Text checked by a second reader.

## What happens
For some drugs the prescription card shows "Dosing Information". It works out the patient's kidney function from weight and creatinine and highlights the matching dose. When one of the two is missing, the panel says so and shows "N/A". Beside each value is a link to enter it. On a fresh install both links open a window with headings, "Cancel" and "Submit", but without a single field.

So the panel asks for values and leads the prescriber to a dead end; no dose is highlighted. Weight can still be entered elsewhere, under "Anthropometrics". None of the measurement groups that come with CARLOS offers serum creatinine.

## Steps to reproduce
1. Open the Rx page of a synthetic test patient without measurements and choose `ACT METFORMIN 500MG`.
2. On the kidney dosing panel click `[kg ]`. Close the window and click `[umol/L ]`.
3. For comparison open the same address with `groupName=Vitals` instead of `groupName=Renal Dosing`.

## Expected
Both links open a window with a field for the weight and a field for serum creatinine.

## Actual
The window has no field. With `groupName=Vitals` it shows five measurements with their fields.

## Cause
Both links ask for a measurement group called "Renal Dosing":
https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/RenalDosing.jsp#L256-L262
https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/RenalDosing.jsp#L268-L274

No migration creates this group. These are the groups that a fresh install gets:
https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/database/mysql/migration/common/V1.0.10__seed_default_measurement_groups.sql#L11-L37

The two measurement types exist in both provinces: "WT" (`WT`, in kg) and "Serum Creatinine" (`SCR`, in umol/L).

The browser check for this panel creates the group itself when it is missing, so it does not notice:
https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/scripts/rx-renal-correction-playwright-checks.js#L23-L33

## Acceptance criteria
- [ ] On a fresh install, in Ontario and in British Columbia, both links open a window with a weight field (kg) and a serum creatinine field (umol/L).
- [ ] After saving values there and pressing "Refresh", the calculation uses them.
- [ ] A new migration adds the group. A clinic that already has a group with this name keeps it as it is.
- [ ] Unchanged: the calculation, the dosing texts and the other measurement groups.
- [ ] `scripts/rx-renal-correction-playwright-checks.js` uses the group that comes with CARLOS and no longer creates one.

## Context
- Checked on: `release/2026.08` at `32c5f4f151`, installed for Ontario from its Debian packages on Ubuntu 26.04 with synthetic data. British Columbia was read in the migration files, not run.
- Also on `develop` at `01eeb01d95`: yes, read in the code: the same lines in the panel and in the check, and no migration creates the group.
- Related: #7403 (more drugs for this panel), #7350 (creatinine dates on this panel).
- The planned separate prescribing module (CARLOS Rx) must not copy this: a link that asks for a value opens a form that can record it, and the data this form needs comes with the installation.
