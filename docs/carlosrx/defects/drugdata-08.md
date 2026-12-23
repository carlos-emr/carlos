# Rx: the date of the drug data has no year, and the kidney, coverage and price panels show no date

> **Draft, not filed.** Priority: medium. For: `carlos-emr/carlos`. Group: [repair 16](README.md#repair-16). Text checked by a second reader.

## What happens
The Rx page works with several sets of reference data, and none of them says clearly how old it is.

- **Drug catalogue:** the header shows "Updated: Thu, May 28, 5:27 p.m." without the year. On a fresh install this is 28 May 2020, but it reads like this year. Newer drugs, for example Paxlovid, are not found, and nothing hints at the age of the data.
- **Kidney dosing panel, "Limited Use Codes" and the price beside the quantity:** no date and no source. The coverage codes and the prices come from an extract of 30 July 2025.

A prescriber cannot tell whether the data is recent enough to rely on.

## Steps to reproduce
1. Open the Rx page of a synthetic test patient and read "Updated:" in the header.
2. Type `paxlovid` in the drug name box. The answer is "No drug matches this search."
3. Choose `ACT METFORMIN 500MG` and read the kidney dosing panel.
4. Choose `CELEBREX 200MG` and read "Limited Use Codes" and the price.

## Expected
Each place shows the date of its data, with the year, and where the data comes from.

## Actual
The header has a date without a year. The three panels have neither a date nor a source; the price is just "$49.80/30".

## Cause
The date in the header is formatted without the year:
https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/TopLinks2.jspf#L86-L89

The three panels print only their values:
https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/RenalDosing.jsp#L221-L227
https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/LimitedUseCode.jsp#L55-L62
https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/DrugPrice.jsp#L56-L71

The coverage extract carries its date in its first element (`createDate="2025-07-30"`); nothing reads it. A clinic can use its own file instead (`odb_formulary_file`):
https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/prescript/util/LimitedUseLookup.java#L115-L130

The kidney table names no source at all. Its only date is the day the file was created, in a comment (December 2006):
https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/resources/oscar/oscarRx/RenalDosing.xml#L4

## Acceptance criteria
- [ ] The header shows the date of the drug catalogue with its year.
- [ ] When the catalogue is older than a year, the header points this out and still shows the database, its version and the date. (The present warning line cannot simply be reused: it hides those three.)
- [ ] "Limited Use Codes" and the price show the source and the date of the file in use. The date is read from the file, so a clinic with its own file sees the date of that file.
- [ ] `RenalDosing.xml` names its source and the date of its content, and the kidney panel shows both.
- [ ] Unchanged: the messages for "being updated" and "unavailable", and the values on the three panels.
- [ ] `scripts/drugref-ui-state.test.js` checks the header with a date from an earlier year, and `scripts/rx-interactions-renal-luc-playwright-checks.js` finds the date and the source on the panels.

## Context
- Checked on: `release/2026.08` at `32c5f4f151`, installed from its Debian packages on Ubuntu 26.04 with synthetic data. The year 2020 was read in the installed drug database.
- Also on `develop` at `01eeb01d95`: yes, read in the code. The page lines are the same; `LimitedUseLookup` was rewritten there and still reads the same extract without using its date.
- Related: #7403 (more drugs for the kidney table), #7350 (creatinine dates on the same panel).
- Updating the data itself is not part of this ticket.
- The planned separate prescribing module (CARLOS Rx) must not copy this: every panel with reference data shows the source and the full date of that data, and old data is pointed out.
