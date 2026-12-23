# eForms: medication fields leave out current drugs and list finished courses

> **Draft, not filed.** Priority: high. For: `carlos-emr/carlos`. Group: [repair 6](README.md#repair-6). Text checked by a second reader.

## What happens
An eForm can fill in the patient's medications by itself. The Ontario perinatal form does this, for example. These fields do not give the drugs that the patient takes now. Two of them leave out a drug whose directions have no frequency ("Take 1 cap PO as directed x 30 days") and a long-term drug whose supply date has passed. Others list a course that ended weeks ago, or leave out a drug that was typed in by hand. Nothing on the form shows that the list is wrong, so it can be signed and sent as it is.

## Steps to reproduce
1. In Rx, prescribe for a FAKE patient: ramipril 5 mg "Take 1 cap PO as directed x 30 days"; atorvastatin 40 mg "Take 1 tab PO daily x 30 days" with "Long Term: Yes" and a start date some months ago (both under "more" on the card); ibuprofen 400 mg "Take 1 tab PO TID x 7 days" with a start date some weeks ago; and one drug with "CustomDrug". Save.
2. Open an eForm that has text boxes with `oscarDB=druglist_generic`, `druglist_line`, `druglist`, `current_rx` and `current_rx_lt`.
3. Compare them with the view "Active" in Rx. It lists all of these drugs except ibuprofen.

## Expected
Each field lists the drugs of the view "Active", and only those. `current_rx_lt` lists the long-term ones among them.

## Actual
| Field | Missing | Too many |
| --- | --- | --- |
| `druglist_generic`, `druglist_line` | ramipril without a frequency, the long-term drug past its end date | |
| `druglist` | the custom drug | the finished ibuprofen |
| `current_rx` | one of two active prescriptions for the same product | the finished ibuprofen |

`current_rx_lt` was right for these patients, but its query keeps one row per product as well.

## Cause
- `druglist_generic` and `druglist_line` join name, dose and frequency in one `GROUP_CONCAT`. When the frequency is `NULL`, the database drops the whole drug. They also accept only drugs whose end date is less than a week old, long-term or not: [`apconfig.xml:1480-1486`](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/resources/oscar/eform/apconfig.xml#L1480-L1486), [`apconfig.xml:1490-1497`](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/resources/oscar/eform/apconfig.xml#L1490-L1497).
- `druglist` reads the brand name only, which a custom drug does not have, and never looks at the end date: [`apconfig.xml:1473-1476`](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/resources/oscar/eform/apconfig.xml#L1473-L1476).
- `current_rx` and `current_rx_lt` keep one row per product. `current_rx` never looks at the end date: [`apconfig.xml:1441-1449`](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/resources/oscar/eform/apconfig.xml#L1441-L1449), [`apconfig.xml:1453-1461`](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/resources/oscar/eform/apconfig.xml#L1453-L1461).

## Acceptance criteria
- [ ] The first four fields list exactly the drugs that count as current: not archived, and long-term, without an end date, or not past it. `current_rx_lt` lists the long-term ones.
- [ ] A drug without a frequency is listed with its name and dose, a custom drug with its name. Two directions for one drug give two entries.
- [ ] Field names, line breaks and separators stay as they are, so that existing eForms keep working (`BundledDatabaseApSqlUnitTest` checks them).
- [ ] A test runs the five queries on MariaDB for a patient with the cases above. The existing unit test only reads the text of the queries.

## Context
- Checked on: `release/2026.08` at `32c5f4f151`, installed from its Debian packages on Ubuntu 26.04 with synthetic data. The values were read in the answer of the page that fills in the fields of an eForm.
- Also on `develop` at `01eeb01d95`: yes, the same queries.
- Related: #6922 (`BUG-D11-01`: stopped and deleted drugs in these fields, and the grouping that picks one of several rows by chance; best fixed together).
- The planned separate prescribing module (CARLOS Rx) must not copy this: eForm fields get their text from the same list of current drugs as the screen, not from a query of their own.
