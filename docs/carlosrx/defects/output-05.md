# Rx: "Reprint" shows replaced and stopped prescriptions like current ones

> **Draft, not filed.** Priority: medium. For: `carlos-emr/carlos`. Group: [repair 9](README.md#repair-9). Text checked by a second reader.

## What happens
After a dose is corrected with "Edit Rx" and saved again, "Reprint" lists the old and the new prescription side by side, with no mark. The old one opens and prints without a word. The same is true for a drug that was stopped because of an adverse reaction. A wrong or stopped dose can be handed out again.

## Steps to reproduce
1. Open Rx for a FAKE patient. Prescribe ramipril 10 mg once daily and press "Save And Print".
2. In the print window press "Edit Rx", change the dose to 2 capsules and press "Save And Print" again.
3. Open Rx again and press "Reprint".
4. Choose the older line and look at the prescription.

## Expected
The list and the prescription itself say that this version was replaced or stopped, when and why. Printing it asks first.

## Actual
- Both lines look the same: "RAMIPRIL 10MG 2 OD 30 Days 60 Qty Repeats: 0" and "RAMIPRIL 10MG 1 OD 30 Days 30 Qty Repeats: 0". The medication list shows only the new one.
- The old version opens like any other and "Print" works. In the database its drug is archived as "represcribed".
- A drug stopped for an adverse reaction is listed and opens in the same way.

## Cause
- The list is made from every drug row of the patient, and the state of a drug is not looked at: [DrugDaoImpl.java 522-529](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/commn/dao/DrugDaoImpl.java#L522-L529), [SearchDrug3.jsp 1048-1093](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/SearchDrug3.jsp#L1048-L1093).
- Opening a reprint loads all rows and does not check them either: [RxRePrescribe2Action.java 223-246](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/prescript/pageUtil/RxRePrescribe2Action.java#L223-L246). The fax path has no such check: [FrmCustomedPDFServlet.java 1165-1186](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/form/pdfservlet/FrmCustomedPDFServlet.java#L1165-L1186).

## Acceptance criteria
- [ ] The "Reprint" list marks a prescription whose drugs were all replaced, stopped or deleted, in words and not by colour alone, with the date and the reason. When only some of its drugs are affected, it marks those.
- [ ] Opening such a prescription shows the same mark. Print and fax ask for a confirmation, and the paper says that it is a copy of a replaced or stopped prescription.
- [ ] A current prescription is listed, opened and printed as before.
- [ ] Who may reprint and fax again does not change.
- [ ] `scripts/rx-fax-reprint-represcribe-playwright-checks.js` covers a replaced, a stopped and a current prescription.

## Context
- Checked on: `release/2026.08` at `32c5f4f151`, installed from its Debian packages on Ubuntu 26.04 with synthetic data. No fax was sent; that half is read from the code.
- Also on `develop` at `01eeb01d95`: yes, the same code.
- Related: #6915 (other defects of reprints).
- The planned separate prescribing module (CARLOS Rx) must not copy this: every prescription has a visible state (current, replaced, stopped), and a prescription that is not current carries that state on the screen and on paper.
