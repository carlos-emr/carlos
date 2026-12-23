# Flowsheets: one drug without a start date makes the whole flowsheet fail with an error page

> **Draft, not filed.** Priority: medium. For: `carlos-emr/carlos`. Group: no repair of its own: any time, or together with a change nearby. Text checked by a second reader.

## What happens
A flowsheet, for example the one for diabetes, lists the patient's drugs in a side box. When one of these drugs has no start date, the page stops there and the user gets an error page. Measurements, targets and reminders of this patient cannot be seen on any medical flowsheet. The message does not say that one drug is the reason.

## Steps to reproduce
1. Take a FAKE patient with ICD-9 250 in the Disease Registry and one drug prescribed in Rx. In the chart, "Measurements" lists "Diabetes Flowsheet". It opens.
2. Empty the start date of the drug in the database (`rx_date` = `NULL`). The Rx page refuses an empty start date, but an import of patient files can store such a drug (read in the code; the import is off by default).
3. Open "Diabetes Flowsheet" again.

## Expected
The flowsheet opens. The drug is listed without a date.

## Actual
"CARLOS Error: 500", on every visit. The heart failure flowsheet of the same patient fails too, and a stopped drug has the same effect as a current one.

The page behind "Custom Print" opens, but fails in the same way when the drug is linked to the flowsheet and a date range is chosen for it. Without a range it prints "Date: null".

## Cause
- The side box reads the start date without a check, before it asks whether the drug is current: [`TemplateFlowSheetPage.jspf:629-635`](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/encounter/oscarMeasurements/TemplateFlowSheetPage.jspf#L629-L635). The linked drugs further down on the same page do check it: [`TemplateFlowSheetPage.jspf:1032-1036`](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/encounter/oscarMeasurements/TemplateFlowSheetPage.jspf#L1032-L1036).
- The print page compares the date with the range without a check: [`TemplateFlowSheetPrint.jsp:942-948`](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/encounter/oscarMeasurements/TemplateFlowSheetPrint.jsp#L942-L948).
- The import stores an empty date when the file has none: [`CdsMedicationPersister.java:133-136`](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/demographic/cdsimport/service/CdsMedicationPersister.java#L133-L136), [`CdsTemporalDto.java:164-166`](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/demographic/cdsimport/dto/CdsTemporalDto.java#L164-L166). Its migration allows this: [`V1.0.59.8.1__cds_import_ledger.sql:237-240`](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/database/mysql/migration/common/V1.0.59.8.1__cds_import_ledger.sql#L237-L240).

## Acceptance criteria
- [ ] The flowsheet and its print page, also with a date range, open for a patient with a drug that has no start date. The drug is listed, with "Unknown" or nothing where the date is missing, never "null".
- [ ] Drugs with a start date are listed as before, and a date range still leaves out what lies outside.
- [ ] `scripts/flowsheet-dx-drug-links-playwright-checks.js` gets a patient with such a drug.

## Context
- Checked on: `release/2026.08` at `32c5f4f151`, installed from its Debian packages on Ubuntu 26.04 with synthetic data. The date was emptied by hand, no file was imported.
- Also on `develop` at `01eeb01d95`: yes, the same lines.
- Related: #6926 (`W3B-D09-05`: a graph of lab values fails on a drug without an end date), #6915 (`W2B-D05-05`: the timeline in Rx fails on a drug without a product number or an end date).
- The planned separate prescribing module (CARLOS Rx) must not copy this: a missing date is a normal value, and one faulty row never takes a page away.
