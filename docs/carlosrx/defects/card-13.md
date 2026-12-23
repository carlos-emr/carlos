# Rx: Text that is too long for a box on the card is cut off at Save without a message

> **Draft, not filed.** Priority: medium. For: `carlos-emr/carlos`. Group: no repair of its own: any time, or together with a change nearby. Text checked by a second reader.

## What happens
Several boxes on a prescription card take any amount of text, but the database keeps only a part. The rest is cut off when the prescription is saved. The answer is "saved", and nobody learns that the end of the sentence is missing. For the protocol, the dispense interval or the outside provider this can change the meaning of the record.

## Steps to reproduce
1. In Rx for a FAKE patient, add `RAMIPRIL 10MG` with "Take 1 cap PO daily x 30 days". Open "more" and paste a text of 130 letters into "Dispense Interval" and one of 300 letters into "Protocol Reference".
2. Press "Save".
3. Click the drug in the medication list and, on the page that opens, the text in the last column. This window shows the stored record.

## Expected
The box does not take more than can be kept, or Save names the field that is too long.

## Actual
Saved without a message.

| Box | Typed | Kept |
| --- | --- | --- |
| Dispense Interval | 130 | 100 |
| Protocol Reference | 300 | 255 |
| Name of the outside provider | 130 | 101 |
| OHIP No of the outside provider | 25 | 20 |
| Method | 70 | 50 |
| Route, Frequency | 130 | 120 |
| Comment | 300 | 300 |

The drug name is the only box with a limit (120 letters). A longer name is put back to the old one, also without a message.

## Cause
- The boxes have no limit, for example [prescribe.jsp 493-494](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/prescribe.jsp#L493-L494), [prescribe.jsp 506-514](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/prescribe.jsp#L506-L514), [prescribe.jsp 568-569](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/prescribe.jsp#L568-L569). Save does not check the length either: [RxWriteScript2Action.java 1979-1982](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/prescript/pageUtil/RxWriteScript2Action.java#L1979-L1982).
- The columns are shorter: [V1__baseline_schema.sql 2881](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/database/mysql/migration/common/V1__baseline_schema.sql#L2881), [V1__baseline_schema.sql 2887](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/database/mysql/migration/common/V1__baseline_schema.sql#L2887), [V1__baseline_schema.sql 2897](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/database/mysql/migration/common/V1__baseline_schema.sql#L2897).
- The packages run the database in a mode that shortens text instead of refusing it: [60-carlos-emr.cnf 36-44](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/debian/assets/mariadb/60-carlos-emr.cnf#L36-L44).
- The REST interface already refuses text that is too long: [DrugConverterImpl.java 125](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/webserv/rest/conversion/DrugConverterImpl.java#L125). The page does not use this check.
- The name that is put back: [SearchDrug3.jsp 1840-1843](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/SearchDrug3.jsp#L1840-L1843).

## Acceptance criteria
- [ ] Every text box of the card has a limit that fits its column, or the server refuses longer text and names the drug and the field.
- [ ] One place holds the limits for the page and for the REST interface.
- [ ] A refused save keeps everything that was entered. A drug name that is too long gets a message.
- [ ] Unchanged: directions, special instruction and comment keep their present length, and texts with accents at exactly the limit are stored completely (they are today).
- [ ] `scripts/rx-card-options-playwright-checks.js` saves each field at its limit and one letter above.

## Context
- Checked on: `release/2026.08` at `32c5f4f151`, installed from its Debian packages on Ubuntu 26.04 with synthetic data.
- Also on `develop` at `01eeb01d95`: yes, the same boxes and columns.
- Related: #6892 (field widths and database modes in general; it does not name the prescription fields), #6424 (merged; added the check to the REST interface and the favourites).
- The planned separate prescribing module (CARLOS Rx) must not copy this: each field has one limit, the same on the page, on the server and in the database, and longer text is refused with the name of the field.
