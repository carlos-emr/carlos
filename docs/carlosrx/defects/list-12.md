# Rx: ReRx followed by the long-term switch saves two active copies of one drug

> **Draft, not filed.** Priority: medium. For: `carlos-emr/carlos`. Group: no repair of its own: any time, or together with a change nearby. Text checked by a second reader.

## What happens
A prescriber ticks a drug for renewal and then, before staging it, changes its long-term switch in the same list. After the save the patient has the drug twice, both active, one long-term and one not. No message tells the prescriber. When the renewal also changed the dose, the chart and a new consultation list both doses as current. Stopping one of them leaves the other active.

## Steps to reproduce
1. A FAKE patient has one active atorvastatin 40 mg "Take 1 tab PO daily x 90 days".
2. In Rx, tick "ReRx" of this drug.
3. Turn on its long-term switch ("LT Med") and confirm.
4. Press "Stage Medication", change the directions to "Take 2 tabs PO daily x 90 days", and save.

## Expected
One active atorvastatin, as after a normal renewal.

## Actual
Two active rows for atorvastatin: one is long-term and has the old directions, the other has the new ones. No message. With unchanged directions there are also two active rows in Rx, but the chart merges them into one line. Without step 3 the same renewal leaves one active row.

## Cause
- The switch archives the row that was ticked and saves a new copy with another number: [`RxWriteScript2Action.java:2619-2629`](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/prescript/pageUtil/RxWriteScript2Action.java#L2619-L2629). The page keeps the old number among the ticked drugs, because the switch only loads the list again: [`SearchDrug3.jsp:1381-1382`](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/SearchDrug3.jsp#L1381-L1382), [`SearchDrug3.jsp:2875-2881`](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/SearchDrug3.jsp#L2875-L2881). The list then shows no tick, but the box with "Stage Medication" still counts one.
- Staging finds the drug by number and does not ask whether it is still active: [`DrugDaoImpl.java:492-501`](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/commn/dao/DrugDaoImpl.java#L492-L501).
- The save accepts a source that is already archived and goes on, so nothing archives the new long-term copy: [`RxWriteScript2Action.java:3264-3274`](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/prescript/pageUtil/RxWriteScript2Action.java#L3264-L3274).

## Acceptance criteria
- [ ] After these steps there is one active row, with the new directions, and it is long-term as chosen.
- [ ] When the ticked row was replaced in the meantime, Rx renews the row that replaced it, or says so and stages nothing. A second open window behaves in the same way.
- [ ] Unchanged: an old, stopped drug can be renewed from the history page.
- [ ] `scripts/rx-represcribe-long-term-playwright-checks.js` gets this order of clicks and counts the active rows.

## Context
- Checked on: `release/2026.08` at `32c5f4f151`, installed from its Debian packages on Ubuntu 26.04 with synthetic data.
- Also on `develop` at `01eeb01d95`: yes, the same behaviour in the code, at shifted lines.
- Related: #5169 (the new copy that the switch saves).
- The planned separate prescribing module (CARLOS Rx) must not copy this: a renewal belongs to the medication, not to one stored version of it, and the save refuses to leave two active copies of the same prescription.
