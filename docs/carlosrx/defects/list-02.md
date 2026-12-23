# Rx: the printed drug profile leaves out a second dose of the same drug and shows finished courses as current

> **Draft, not filed.** Priority: high. For: `carlos-emr/carlos`. Group: [repair 15](README.md#repair-15). Text checked by a second reader.

## What happens
The medication list printed from Rx ("Patient Drug Profile") can miss a part of the treatment. When a patient takes one drug in two ways, for example metformin 2 tablets in the morning and 1 in the evening, only one of the two lines is on the paper. A course that ended weeks ago is printed like a current drug. Messenger attaches the same page as "Current prescriptions". A patient, a pharmacy or a hospital that relies on it gets a wrong list.

## Steps to reproduce
1. In Rx, prescribe metformin 500 mg "Take 2 tabs PO QAM x 90 days" for a FAKE patient and save. Then prescribe the same metformin "Take 1 tab PO QPM x 90 days" and save. (One product cannot be staged twice before a save.)
2. Prescribe a course that is already over, for example ibuprofen 400 mg "Take 1 tab PO TID x 7 days" with a "Start Date" some weeks ago (under "more" on the card), and save.
3. Press "Print" above the medication list. In the print window press "Show All".
4. In the chart, press "+" at "Messenger", then "Attach Demographic", and "Preview" beside "Current prescriptions".

## Expected
One line for each dose that the patient takes. A finished or stopped drug is left out, or says that it is finished or stopped. The list on the screen shows both doses, and the finished course in grey with 0 days left.

## Actual
- The paper has the evening dose and the finished course, without a mark. The morning dose is missing. It is the same from all six views of the list.
- After one press on an order arrow in Rx, the paper has the morning dose instead of the evening dose.
- A "ReRx" tick selects what is printed. With only the morning dose ticked, the page is empty. With only the evening dose ticked, that line is printed.
- Only "Show All" has both doses. It prints stopped, replaced and finished drugs like current ones.
- The PDF that Messenger previews has one dose of metformin and the finished course.

## Cause
- The page uses an older query that keeps one row per product code and does not look at the directions: [`PrintDrugProfile2.jsp:204-205`](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/PrintDrugProfile2.jsp#L204-L205), [`DrugDaoImpl.java:373-407`](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/commn/dao/DrugDaoImpl.java#L373-L407). The newer `UniqueMedicationList` keeps two regimens apart.
- The query takes every row that is not archived, whatever its end date. Which dose wins depends on the order set with the arrows: [`DrugDaoImpl.java:288-292`](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/commn/dao/DrugDaoImpl.java#L288-L292).
- The page prints a date and a text only. Its mark for the status is always empty: [`PrintDrugProfile2.jsp:208-226`](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/PrintDrugProfile2.jsp#L208-L226).
- Messenger opens the same page: [`MsgPdfAttachmentResolver.java:172-176`](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/messenger/pageUtil/MsgPdfAttachmentResolver.java#L172-L176).

## Acceptance criteria
- [ ] Two directions for one drug give two lines, on paper and in the Messenger PDF. The arrows change the order only.
- [ ] A finished course is not printed as current. In "Show All" every stopped, replaced or finished drug says so in words, with its date.
- [ ] Unchanged: a renewed drug appears once, with the newest directions, and a long-term drug past its end date stays on the list.
- [ ] `scripts/rx-print-profile-playwright-checks.js` and `scripts/messenger-pdf-attachments-server-render-playwright-checks.js` get a patient with two doses of one drug and a finished course.

## Context
- Checked on: `release/2026.08` at `32c5f4f151`, installed from its Debian packages on Ubuntu 26.04 with synthetic data.
- Also on `develop` at `01eeb01d95`: yes, the same code.
- Related: #6915 (`MED1-D05-05`: "Show All" and "Show Current" drop the ticked selection).
- The planned separate prescribing module (CARLOS Rx) must not copy this: the paper is made from the same list as the screen, one line per regimen, and every line that is not current says why.
