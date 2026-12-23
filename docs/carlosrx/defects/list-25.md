# Forms: Vascular Tracker and Health Passport fill in stopped or long finished drugs

> **Draft, not filed.** Priority: low. For: `carlos-emr/carlos`. Group: [repair 6](README.md#repair-6). Text checked by a second reader.

## What happens
Two older forms fill in the patient's medications by themselves. The Vascular Tracker lists stopped and long finished drugs under "Medications" beside the current ones, without a mark. The British Columbia Health Passport fills in drugs whose course ended long ago. A reader takes both lists for what the patient takes today. Neither form is offered for new entries by default, so this concerns clinics that switched them on.

## Steps to reproduce
1. In Rx, prescribe for a FAKE patient metformin for 30 days, amlodipine for 60 days and ramipril for 7 days. Stop amlodipine with "Discon". Move the dates of the ramipril back by a year in the database (`rx_date` and `end_date` in `drugs`).
2. Open a new Vascular Tracker for this patient: `/form/SetupForm?formName=VTForm&demographic_no=<patient number>&formId=0`.
3. Open a new Health Passport: `/form/formbchppg1?demographic_no=<patient number>&formId=0`.

## Expected
Only the current drug, metformin, or each drug with its state.

## Actual
- The Vascular Tracker lists all three alike, each with its start date and its planned length.
- The Health Passport has "RAMIPRIL 10MG" in the first line and metformin in the second.

## Cause
- The Vascular Tracker takes the whole list of the patient's drugs, which holds stopped ones on purpose, and asks for no state: [`FrmSetupForm2Action.java:300-305`](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/form/pageUtil/FrmSetupForm2Action.java#L300-L305).
- The Health Passport takes every row that is not archived, whatever its end date, and stops after 14: [`formbchppg1.jsp:82-99`](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/form/formbchppg1.jsp#L82-L99).
- Read in the code, not run: the supplied diabetes report counts patients "with current ACE inhibitors" by the planned end date alone. It counts stopped and deleted drugs, and misses long-term drugs past their end date: [`ClinicalReports.xml:87-89`](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/resources/oscar/oscarReport/ClinicalReports/ClinicalReports.xml#L87-L89).

## Acceptance criteria
- [ ] Both forms fill in the drugs that are current: not archived, and long-term, without an end date, or not past it.
- [ ] A long-term drug past its end date is still filled in.
- [ ] When there are more drugs than lines, the form says so.
- [ ] Forms that are already saved keep their text.
- [ ] The report counts current drugs by the same rule.
- [ ] `scripts/form-vt-save-refusal-playwright-checks.js` or a check beside it opens a new Vascular Tracker for a patient with a stopped drug.

## Context
- Checked on: `release/2026.08` at `32c5f4f151`, installed from its Debian packages on Ubuntu 26.04 with synthetic data.
- Also on `develop` at `01eeb01d95`: yes, the same code.
- Related: #6942 (other faults of the supplied report file), #7414 (open pull request that rebuilds supplied forms).
- The planned separate prescribing module (CARLOS Rx) must not copy this: forms and reports ask one service for the current drugs and do not filter by themselves.
