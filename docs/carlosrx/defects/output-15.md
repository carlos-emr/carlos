# Rx: Renewed drugs print in the reverse order of the screen, and a reload turns the screen round

> **Draft, not filed.** Priority: low. For: `carlos-emr/carlos`. Group: [repair 9](README.md#repair-9). Text checked by a second reader.

## What happens
The prescriber arranges and checks the drugs in one order, and the paper, the PDF and the fax show another. Drugs added by search are printed as they stand on the screen. Renewed drugs, favourites and custom drugs are printed the other way round. Closing Rx and opening it again also turns the order on the screen. This makes the last check, screen against paper, harder and easier to get wrong.

## Steps to reproduce
1. Use a FAKE patient with ramipril, amlodipine and metformin in the medication list. Tick "ReRx" for each, in this order, and press "Stage Medication".
2. Press "Save And Print" and compare the screen with the prescription.
3. For a second case, add three drugs by search, reload the page and look at the cards again.

## Expected
Screen, paper, PDF, fax and chart text show the same order, and it stays the same after a reload.

## Actual
- Cards: ramipril, amlodipine, metformin. Paper and PDF: metformin, amlodipine, ramipril.
- With drugs added by search, screen and paper agree at first. After a reload the cards are turned round.

## Cause
- The print and the fax list the drug that was added last first: [DrugDaoImpl.java 551-553](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/commn/dao/DrugDaoImpl.java#L551-L553). Drugs are kept in the order of adding: [RxSessionBean.java 272](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/prescript/pageUtil/RxSessionBean.java#L272).
- A drug from the search is put at the top of the screen: [SearchDrug3.jsp 2418-2424](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/SearchDrug3.jsp#L2418-L2424). Favourites, renewed drugs and reloaded cards are put at the bottom: [SearchDrug3.jsp 1982](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/SearchDrug3.jsp#L1982), [SearchDrug3.jsp 2812-2813](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/SearchDrug3.jsp#L2812-L2813), [SearchDrug3.jsp 1911-1917](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/SearchDrug3.jsp#L1911-L1917).

## Acceptance criteria
- [ ] For drugs from search, renewal, favourites and custom drugs, and for a mix of them, the order on paper, PDF, fax and in the chart text is the order on the screen.
- [ ] The order on the screen is the same after a reload.
- [ ] A reprint keeps the order in which the prescription was first printed.
- [ ] `scripts/rx-renewal-fields-playwright-checks.js` or a new check compares the cards with the prescription for a mix of drugs. `FrmCustomedPDFServletUnitTest.shouldKeepPreviewOrder_whenRequestBodyMatchesRecord` still passes.

## Context
- Checked on: `release/2026.08` at `32c5f4f151`, installed from its Debian packages on Ubuntu 26.04 with synthetic data. That favourites and custom drugs behave like renewed drugs is read from the code.
- Also on `develop` at `01eeb01d95`: yes, the same code.
- The planned separate prescribing module (CARLOS Rx) must not copy this: a prescription has one order, the one on the screen. It is saved with the prescription, and every output uses it.
