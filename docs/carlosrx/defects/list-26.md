# Rx: "Print" prints only the drugs ticked for ReRx and does not say so

> **Draft, not filed.** Priority: medium. For: `carlos-emr/carlos`. Group: [repair 15](README.md#repair-15). Text checked by a second reader.

## What happens
"Print" above the medication list opens a "Patient Drug Profile" to print for the patient or a hospital. When a drug is ticked for renewal ("ReRx") at that moment, the profile holds only the ticked drug. The page has the same title and does not say that drugs are left out. A tick that was forgotten, or one that is still there after a reload, turns a complete list into a list of one drug.

## Steps to reproduce
1. A FAKE patient has two or more current drugs. Tick "ReRx" for one of them.
2. Click "Print" above the medication list.

## Expected
All current drugs, as on the screen. Or the page says that this is a selection, for example "Selected drugs only: 1 of 3".

## Actual
"Patient Drug Profile" has one drug and no notice. The tick is still there after a reload of Rx, and "Print" then gives the same short list. With no tick, all current drugs are printed.

## Cause
"Print" reads the ReRx boxes and sends their numbers as a selection: [`SearchDrug3.jsp:813-826`](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/SearchDrug3.jsp#L813-L826). The code does this on purpose, but nothing on the screen or on the paper says so. The page leaves out every other drug without a word: [`PrintDrugProfile2.jsp:92-100`](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/PrintDrugProfile2.jsp#L92-L100), [`PrintDrugProfile2.jsp:208-212`](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/PrintDrugProfile2.jsp#L208-L212).

## Acceptance criteria
- [ ] A profile that leaves out current drugs says so on the page and on the paper, with the numbers ("Selected drugs only: 1 of 3"), and offers the whole list with one click.
- [ ] To decide: whether a ReRx tick should select drugs for "Print" at all, or whether printing a part gets its own button.
- [ ] Without a tick, "Print" gives all current drugs, and "Show All" still adds the earlier ones.
- [ ] `scripts/rx-print-profile-playwright-checks.js` prints with one tick set and finds the notice or all drugs.

## Context
- Checked on: `release/2026.08` at `32c5f4f151`, installed from its Debian packages on Ubuntu 26.04 with synthetic data.
- Also on `develop` at `01eeb01d95`: yes, the same lines.
- Related: #6915 (`MED1-D05-05`: "Show All" and "Show Current" on this page drop the selection).
- The planned separate prescribing module (CARLOS Rx) must not copy this: a tick has one meaning, and every paper list says whether it is complete.
