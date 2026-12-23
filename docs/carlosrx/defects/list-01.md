# Rx: a drug stopped or changed today still counts as current in new consultations and on flowsheets

> **Draft, not filed.** Priority: high. For: `carlos-emr/carlos`. Group: [repair 6](README.md#repair-6). Text checked by a second reader.

## What happens
For a day after a drug is stopped or its dose is changed, two places still treat the old prescription as current. A new consultation request lists the stopped drug, and both doses of a changed drug, under current medications. The "Current Patients Rx List" on flowsheets does the same. Rx and the charts are right at the same moment, so nobody expects it. The specialist can get a wrong medication list.

## Steps to reproduce
1. In Rx, prescribe for a FAKE patient metformin 500 mg "Take 1 tab PO BID" and amlodipine 5 mg "Take 1 tab PO daily", and save.
2. Tick "ReRx" for metformin, press "Stage Medication", change the directions to "Take 2 tabs PO BID x 90 days" and save. Stop amlodipine with "Discon".
3. Open a new consultation request for this patient. This part needs `CONSULTATION_AUTO_INCLUDE_MEDICATIONS=true`: off in the package, on in OSCAR 19, and kept when a clinic moves from there.
4. Open a flowsheet, for example "Diabetes Flowsheet" under "Measurements" in the chart (offered when ICD-9 `250` is in the Disease Registry). This part needs no setting.

## Expected
One line in every place: metformin, 2 tablets BID.

## Actual
- Rx, both charts, the printed profile and "Import" on the consultation show that one line.
- The new consultation and the flowsheet show three: the new metformin, amlodipine, and the old metformin. On the flowsheet the directions are in the tooltip.
- 23 hours after the change the old lines are still there, after 25 hours they are gone (dates moved in the database).
- When the renewal is deleted with "Del", Rx has no current metformin, but both places still list the old dose.

## Cause
- The shared list may return a stopped or replaced row on purpose, for pages that show history: [`UniqueMedicationList.java:55-60`](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/prescript/data/UniqueMedicationList.java#L55-L60). So each reader has to leave archived rows out. The chart print does: [`CaseManagementPrintPdf.java:503`](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/casemgmt/service/CaseManagementPrintPdf.java#L503).
- The consultation text and the flowsheet only ask `isCurrent()`: [`RxInformation.java:46-53`](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/demographic/data/RxInformation.java#L46-L53), [`TemplateFlowSheetPage.jspf:620-635`](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/encounter/oscarMeasurements/TemplateFlowSheetPage.jspf#L620-L635).
- `isCurrent()` accepts an end date up to 24 hours back, so that the last day of a course counts in full. For a stopped or replaced row the end date is the moment of the stop, so it stays "current" for 24 more hours: [`RxPrescriptionData.java:1517-1520`](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/prescript/data/RxPrescriptionData.java#L1517-L1520), [`RxPrescriptionData.java:1586-1592`](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/prescript/data/RxPrescriptionData.java#L1586-L1592).
- The same text goes out through REST, for new consultations and in the patient summary (read in the code, not run): [`ConsultationWebService.java:241-245`](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/webserv/rest/ConsultationWebService.java#L241-L245), [`ConsultationWebService.java:478-482`](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/webserv/rest/ConsultationWebService.java#L478-L482), [`RxManagerImpl.java:197-201`](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/managers/RxManagerImpl.java#L197-L201).
- Behind it: nearly every reader has its own rule for "current". The nearest one is private, and it does not yet count a drug without an end date: [`UniqueMedicationList.java:115-121`](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/prescript/data/UniqueMedicationList.java#L115-L121).

## Acceptance criteria
- [ ] After a stop, a renewal or a deletion, the text of a new consultation, the list on the flowsheet and the REST answers hold only the drugs that are still active.
- [ ] One method decides whether a drug is current (not archived, and long-term, without an end date, or not past it; imported drugs keep their own mark), and these readers use it.
- [ ] Unchanged: the last day of a course counts in full. A long-term drug past its end date and two different directions for one drug are listed. Pages that show history still show stopped drugs.
- [ ] `RxUniquePrescriptionsUnitTest` gets a drug stopped an hour ago and a changed dose. `scripts/rx-unique-medication-list-playwright-checks.js` compares Rx, chart, consultation and flowsheet after a stop and a renewal.

## Context
- Checked on: `release/2026.08` at `32c5f4f151`, installed from its Debian packages on Ubuntu 26.04 with synthetic data. The REST answers were only read in the code.
- Also on `develop` at `01eeb01d95`: yes, the same code, some of it at shifted lines.
- Related: #6915 (`BUG-D05-05`: a drug stopped as "Entered in Error" stays current until its planned end; another cause), #6933 (`W3B-D15-03`: "Import" leaves out long-term drugs; another reader with its own rule).
- The planned separate prescribing module (CARLOS Rx) must not copy this: one function on the server decides whether a drug is current, and every list, print, form and chart asks it.
