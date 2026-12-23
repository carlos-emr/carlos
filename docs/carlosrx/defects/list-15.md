# Rx: "Del" does not name the drug, and deleting a renewal leaves no active prescription

> **Draft, not filed.** Priority: medium. For: `carlos-emr/carlos`. Group: no repair of its own: any time, or together with a change nearby. Text checked by a second reader.

## What happens
"Del" in the medication list asks "Are you sure you wish to delete the selected prescriptions?" The question does not say which drug. "Del" stands beside "Discon", so a wrong click is easy, and there is no way to undo it. When the deleted row was a renewal, the prescription before it stays replaced. The patient then has no active prescription for a drug that he still takes, and nothing says so.

## Steps to reproduce
1. In Rx, prescribe metformin 500 mg for a FAKE patient, save, and renew it once with "ReRx" and "Stage Medication".
2. Click "Del" on the new row and confirm.
3. Look at the view "Current", then at "All".

## Expected
The question names the drug and its directions. Before a renewal is deleted, Rx says that no active prescription will be left.

## Actual
The question names no drug. Afterwards there is no message. "Current" has no metformin at all. In "All" the deleted row is struck through, still shows its days left and a "Discon" link, and has no word "deleted". The only way back is to prescribe the drug again.

## Cause
- The question is a fixed text, and the page loads again right after the deletion: [`SearchDrug3.jsp:2002-2028`](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/SearchDrug3.jsp#L2002-L2028), [`oscarResources_en.properties:242`](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/resources/oscarResources_en.properties#L242).
- The deletion only archives this row. The row that it had replaced stays archived: [`RxDeleteRx2Action.java:253`](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/prescript/pageUtil/RxDeleteRx2Action.java#L253).
- The list does not count "deleted" as a stop. So it offers "Discon" and shows no reason: [`ListDrugs.jsp:363-369`](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/ListDrugs.jsp#L363-L369).

## Acceptance criteria
- [ ] The question names the drug, its strength and its directions.
- [ ] When the row was a renewal, the question says that no active prescription will be left, and offers to make the earlier one active again.
- [ ] In "All" a deleted row says "Deleted" with its date and offers no "Discon".
- [ ] To decide: whether a deletion can be taken back while Rx is open.
- [ ] Unchanged: a deleted drug that was no renewal just leaves the list.
- [ ] `scripts/rx-delete-drug-playwright-checks.js` covers a renewed drug and the text of the question.

## Context
- Checked on: `release/2026.08` at `32c5f4f151`, installed from its Debian packages on Ubuntu 26.04 with synthetic data.
- Also on `develop` at `01eeb01d95`: yes, the same code in the page.
- Related: #6915 ("Finding 321": "All" still offers "Discon", "Del" and ReRx on a deleted drug).
- The planned separate prescribing module (CARLOS Rx) must not copy this: every question names the drug, a deletion can be undone, and a deleted renewal never silently ends the treatment.
