# Rx: the long-term switch and the order arrows cannot be used with the keyboard

> **Draft, not filed.** Priority: low. For: `carlos-emr/carlos`. Group: no repair of its own: any time, or together with a change nearby. Text checked by a second reader.

## What happens
People who work with the keyboard or a screen reader cannot use parts of the medication list. The long-term switch and the arrows for the order cannot be reached with the Tab key and have no name. The box that asks why a drug is stopped does not take the focus, so the next key press still goes to the list behind it.

## Steps to reproduce
1. Open Rx for a FAKE patient with two or more current drugs.
2. Go through the list with the Tab key.
3. Go to "Discon" of the first drug. Press Enter, then Tab, then Escape.

## Expected
Every control can be reached and used with the keyboard, and a screen reader says what it does and for which drug.

## Actual
- The switch in the column "LT Med" and the arrows at the end of the row are passed over.
- The box "Hide from CPP" can be reached but has no name.
- The Discontinue box opens, but the focus stays on the link. Tab goes on through the list and reaches the box only after everything else on the page. Escape does not close it. A screen reader is not told that a question is open.

## Cause
- The real checkbox behind the switch is not displayed, and its label is empty: [`ListDrugs.jsp:110-113`](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/ListDrugs.jsp#L110-L113), [`ListDrugs.jsp:323-325`](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/ListDrugs.jsp#L323-L325).
- The arrows are pictures with a click and without a text: [`ListDrugs.jsp:430-437`](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/ListDrugs.jsp#L430-L437).
- "Hide from CPP" has no label: [`ListDrugs.jsp:427`](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/ListDrugs.jsp#L427).
- The Discontinue box is a plain block that is only made visible: [`SearchDrug3.jsp:1256-1259`](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/SearchDrug3.jsp#L1256-L1259), [`SearchDrug3.jsp:2110-2115`](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/SearchDrug3.jsp#L2110-L2115).

## Acceptance criteria
- [ ] The switch, both arrows and "Hide from CPP" are reached with Tab, work with Space or Enter, show the focus, and have a name with the drug in it, for example "Long-term: ramipril 10 mg".
- [ ] The Discontinue box is a dialog: the focus goes to the reason, stays inside, Escape cancels, and the focus goes back to the link.
- [ ] Mouse use stays as it is.
- [ ] A user who may not change prescriptions still sees the switch, but cannot change it.
- [ ] A browser check runs these steps with the keyboard only, for example in `scripts/rx-profile-reorder-playwright-checks.js` and `scripts/rx-discontinue-actions-playwright-checks.js`.

## Context
- Checked on: `release/2026.08` at `32c5f4f151`, installed from its Debian packages on Ubuntu 26.04 with synthetic data.
- Also on `develop` at `01eeb01d95`: yes, the same code.
- Related: #7036 (item 47 plans a general accessibility pass in the browser checks).
- The planned separate prescribing module (CARLOS Rx) must not copy this: every control is a real button, checkbox or link with a name, and every question is a real dialog.
