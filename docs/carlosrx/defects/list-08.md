# Rx: the Discontinue box opens with "Adverse reaction" already chosen

> **Draft, not filed.** Priority: high. For: `carlos-emr/carlos`. Group: [repair 6](README.md#repair-6). Text checked by a second reader.

## What happens
When a prescriber stops a drug, a box asks for the reason. "Adverse reaction" is already chosen, because it is the first entry of the list. There is no empty choice. Who presses "Discontinue" without looking at the list records an adverse reaction that never happened. It goes on the drug, into a signed chart note, and into the question that the next prescriber gets when the drug is prescribed again.

## Steps to reproduce
1. In Rx, prescribe ramipril 10 mg for a FAKE patient and save.
2. Click "Discon" in the medication list. Do not touch the reason. Press "Discontinue".
3. Look at the drug in the view "All", and at the chart notes.
4. Prescribe the same ramipril again.

## Expected
The box opens without a reason. The drug can be stopped only after a reason was chosen.

## Actual
The drug is stopped with the reason `adverseReaction`. A signed note says "Discontinued reason: adverseReaction". In step 4 Rx asks: "This drug was discontinued on 2026/12/23 because of adverseReaction are you sure you want to continue it?"

## Cause
- The list starts with this entry and has no empty one: [`SearchDrug3.jsp:1260-1278`](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/SearchDrug3.jsp#L1260-L1278).
- Opening the box sets the drug only, never the reason: [`SearchDrug3.jsp:2110-2115`](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/SearchDrug3.jsp#L2110-L2115).
- The server cannot know that nobody chose the reason, and writes it into the signed note: [`RxDeleteRx2Action.java:473-484`](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/prescript/pageUtil/RxDeleteRx2Action.java#L473-L484).

## Acceptance criteria
- [ ] The box opens with an empty choice ("Choose a reason") and an empty comment, for every drug.
- [ ] Without a reason nothing is stopped, and the box says what is missing. The server still refuses it.
- [ ] Unchanged: all present reasons and their stored codes.
- [ ] `scripts/rx-discontinue-actions-playwright-checks.js` presses "Discontinue" without a choice and checks that the drug is unchanged and no note was written.

## Context
- Checked on: `release/2026.08` at `32c5f4f151`, installed from its Debian packages on Ubuntu 26.04 with synthetic data.
- Also on `develop` at `01eeb01d95`: yes, the same code.
- Related: #6915 (`MED1-D05-02`: the box keeps the reason and comment of the last drug; both are best fixed together).
- The planned separate prescribing module (CARLOS Rx) must not copy this: a reason that goes into the record is never chosen in advance, and the server refuses a stop without one.
