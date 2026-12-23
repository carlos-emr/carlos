# Rx: after a reload the ReRx ticks are back but the box with "Stage Medication" is not

> **Draft, not filed.** Priority: medium. For: `carlos-emr/carlos`. Group: no repair of its own: any time, or together with a change nearby. Text checked by a second reader.

## What happens
A prescriber ticks drugs for renewal with "ReRx". When the page is loaded again, for example after "Del" on another drug, the ticks are still there. The box with "Stage Medication", which turns the ticks into a new prescription, is gone. When one more drug is ticked now, the box comes back but stages only this one, although three ticks are shown. The drugs look chosen and are not renewed.

## Steps to reproduce
1. In Rx of a FAKE patient with four drugs, tick "ReRx" for two of them. A box says "You have selected 2 ReRx medications."
2. Press "Del" on another drug, or load the page again.
3. Tick "ReRx" for one more drug and press "Stage Medication".

## Expected
After step 2 the two ticks and the box are both there. Step 3 stages three cards.

## Actual
After step 2 the two ticks are there and the box is not. After step 3 three ticks are shown, the box said 1, and one card is staged.

## Cause
- The ticks are drawn from a list that the server keeps for this patient: [`ListDrugs.jsp:248`](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/ListDrugs.jsp#L248), [`ListDrugs.jsp:345-348`](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/ListDrugs.jsp#L345-L348).
- The box counts a second list in the page, which starts empty after each load and is never filled from the first one: [`SearchDrug3.jsp:315`](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/SearchDrug3.jsp#L315), [`SearchDrug3.jsp:2839-2849`](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/SearchDrug3.jsp#L2839-L2849).
- "Stage Medication" sends the page's list only: [`SearchDrug3.jsp:2875-2881`](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/SearchDrug3.jsp#L2875-L2881), [`RxRePrescribe2Action.java:812-818`](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/prescript/pageUtil/RxRePrescribe2Action.java#L812-L818).

## Acceptance criteria
- [ ] After a reload, a deletion and a change of the view, the box counts the ticked drugs that are not staged yet, and "Stage Medication" stages exactly these.
- [ ] When a ticked drug is not visible in the chosen view, the box says so.
- [ ] Unchanged: the tick of a staged drug stays, and taking it out removes its card (#3872). "Cancel" in the box takes out only the ticks that are not staged yet. After a save no tick is left.
- [ ] A browser check ticks two drugs, reloads, ticks a third one and counts the staged cards, for example in `scripts/rx-rerx-cancel-playwright-checks.js`.

## Context
- Checked on: `release/2026.08` at `32c5f4f151`, installed from its Debian packages on Ubuntu 26.04 with synthetic data.
- Also on `develop` at `01eeb01d95`: yes, the same code at shifted lines.
- Related: #3872 (why the tick of a staged drug stays).
- The planned separate prescribing module (CARLOS Rx) must not copy this: one list of chosen drugs is the source for the ticks, the counter and the button.
