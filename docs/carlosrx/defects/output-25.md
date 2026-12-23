# Rx: Small faults in the print window, the Reprint list and the pharmacy card

> **Draft, not filed.** Priority: low. For: `carlos-emr/carlos`. Group: no repair of its own: any time, or together with a change nearby. Text checked by a second reader.

## What happens
These faults are small and close together, so one person can correct them in one go. Each of them makes the user doubt what was printed or press a button in vain.

## Actual
- [ ] **The word "null" in the "Reprint" list.** A drug without a length is listed as "VENTOLIN HFA 100MCG 2 QID PRN null 30 Qty". [RxPrescriptionData.java 2182](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/prescript/data/RxPrescriptionData.java#L2182)
- [ ] **A new prescription is missing in the "Reprint" list.** The list is made when Rx is opened. After "Save And Print" the new prescription appears only when Rx is opened again; the medication list beside it is refreshed at once. [SearchDrug3.jsp 1048-1052](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/SearchDrug3.jsp#L1048-L1052), [SearchDrug3.jsp 2261](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/SearchDrug3.jsp#L2261)
- [ ] **"Edit Rx" on a reprint.** The button at the bottom of the window has this name for every prescription. On a reprint it only closes the window, and there is nothing to edit. [SearchDrug3.jsp 2328-2333](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/SearchDrug3.jsp#L2328-L2333)
- [ ] **"Print & Add to encounter note" is grey on every reprint** and nothing says why. [ViewScript2.jsp 1720-1725](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/ViewScript2.jsp#L1720-L1725)
- [ ] **The same button does nothing while the chart is loading its notes.** No print, no text, no message. [ViewScript2.jsp 842-845](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/ViewScript2.jsp#L842-L845)
- [ ] **The signature is stretched.** Paper and PDF press the picture into a fixed box instead of keeping its proportions. A round stamp of 200 x 200 pixels comes out as a flat oval. Preferences recommend about 500 x 150 pixels, which does not fit the box either. [Preview2.jsp 598](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/Preview2.jsp#L598), [FrmCustomedPDFServlet.java 1066-1071](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/form/pdfservlet/FrmCustomedPDFServlet.java#L1066-L1071)
- [ ] **No QR code with two or more drugs.** This has its own ticket: [new-06](new-06.md) ("The QR code on a prescription is usually missing from two drugs on, and it changes some letters and signs").
- [ ] **The QR code follows the wrong person.** It is printed when the logged-in user has switched it on, not when the prescriber has. (Read in the code.) [Preview2.jsp 649-656](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/Preview2.jsp#L649-L656), [FrmCustomedPDFServlet.java 1949-1962](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/form/pdfservlet/FrmCustomedPDFServlet.java#L1949-L1962)
- [ ] **The pharmacy card on the Rx page cannot be opened when the patient has only one pharmacy.** It opens only when another entry of the list is chosen. [TopLinks2.jspf 131](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/TopLinks2.jspf#L131)
- [ ] **Three fields of the print window have no name for a screen reader:** the page size, the fax number and the notes. The words stand beside or above them, but are not connected with them. [ViewScript2.jsp 1693-1694](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/ViewScript2.jsp#L1693-L1694), [ViewScript2.jsp 1735-1736](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/ViewScript2.jsp#L1735-L1736), [ViewScript2.jsp 1822-1827](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/ViewScript2.jsp#L1822-L1827)

## Acceptance criteria
- [ ] Each point above is corrected, or answered in this ticket with the reason why it stays.
- [ ] A grey button has its reason beside it, and a button that cannot do its work says so.
- [ ] Prescriptions with a length, with a signature drawn on the pad and without a QR code look as before.
- [ ] `RxPrescriptionDataNullRepeatUnitTest` or a test beside it covers a drug without a length. `scripts/rx-fax-reprint-represcribe-playwright-checks.js` covers the "Reprint" list after a save and the names of the buttons.

## Context
- Checked on: `release/2026.08` at `32c5f4f151`, installed from its Debian packages on Ubuntu 26.04 with synthetic data, except where a point says that it was read in the code.
- Also on `develop` at `01eeb01d95`: yes, the same code.
- Related: #6915 (item MED1-D05-04: the pharmacy card opens at the wrong place and never shows the e-mail address).
- The planned separate prescribing module (CARLOS Rx) must not copy this: every button either works or says why not, lists are refreshed after a save, and a missing value is left out instead of printed.
