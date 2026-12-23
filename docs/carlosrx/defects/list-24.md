# Rx: a deleted prescription stays on the timeline and on flowsheets without a mark

> **Draft, not filed.** Priority: medium. For: `carlos-emr/carlos`. Group: [repair 6](README.md#repair-6). Text checked by a second reader.

## What happens
A prescription that was entered by mistake can be deleted with "Del". It leaves the medication list, but not every page. "Timeline Drug Profile" still draws its bar up to the planned end when the patient has another prescription of the same product. A flowsheet that has the drug linked still lists it with its date. Nothing marks it as deleted, so a mistake that was corrected looks like a treatment that the patient had.

## Steps to reproduce
1. For a FAKE patient, prescribe metformin 500 mg for 90 days, then prescribe it again for 30 days. Press "Del" on the row with 90 days.
2. Click "Timeline Drug Profile" above the medication list.
3. Prescribe ramipril 10 mg. The patient has ICD-9 250 in the Disease Registry: open "Diabetes Flowsheet" from "Measurements" in the chart and click the ramipril in the box "Current Patients Rx List". It is now linked and has a row on the flowsheet.
4. Press "Del" on the ramipril in Rx and open the flowsheet again.

## Expected
Deleted prescriptions are not drawn and not listed.

## Actual
- The bar of metformin runs three months ahead, although the active prescription ends after one.
- The deleted ramipril still has its row with name and date on the flowsheet, without a mark.
- The timeline also draws a stopped drug, up to the day of the stop, but the list below the picture leaves it out. So it has no box there that could take it off the picture.

## Cause
- The two queries behind these pages return every row for the product, deleted or not: [`DrugDaoImpl.java:473-489`](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/commn/dao/DrugDaoImpl.java#L473-L489).
- The timeline and the graphs of lab values with drugs take them all: [`MeasurementGraphAction22Action.java:213-218`](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/encounter/oscarMeasurements/pageUtil/MeasurementGraphAction22Action.java#L213-L218), [`MeasurementGraphAction22Action.java:234-241`](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/encounter/oscarMeasurements/pageUtil/MeasurementGraphAction22Action.java#L234-L241). So do the flowsheet and its print page: [`TemplateFlowSheetPage.jspf:1018-1037`](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/encounter/oscarMeasurements/TemplateFlowSheetPage.jspf#L1018-L1037), [`TemplateFlowSheetPrint.jsp:888-891`](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/encounter/oscarMeasurements/TemplateFlowSheetPrint.jsp#L888-L891).
- The page around the timeline asks for all products of the patient, but leaves archived ones out of the list below: [`chartDrugProfile.jsp:90-96`](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/chartDrugProfile.jsp#L90-L96), [`chartDrugProfile.jsp:193-197`](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/chartDrugProfile.jsp#L193-L197).
- Renewed and stopped rows are archived too, so `archived` alone does not tell them from deleted ones. [`Drug.isDeleted()`](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/commn/model/Drug.java#L532-L537) does; the shared list of drugs already uses it: [`UniqueMedicationList.java:84-87`](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/prescript/data/UniqueMedicationList.java#L84-L87).

## Acceptance criteria
- [ ] A deleted prescription is on no timeline, graph or flowsheet, and not on the printed flowsheet.
- [ ] Stopped and renewed prescriptions are still drawn, up to the day of the stop or the renewal.
- [ ] A stopped drug can be recognised as stopped, and the picture and the list below it show the same drugs.
- [ ] `MeasurementGraphAction22ActionUnitTest` covers deleted, stopped and renewed rows. `scripts/flowsheet-dx-drug-links-playwright-checks.js` deletes a linked drug.

## Context
- Checked on: `release/2026.08` at `32c5f4f151`, installed from its Debian packages on Ubuntu 26.04 with synthetic data. The graphs of lab values and the print page were only read in the code.
- Also on `develop` at `01eeb01d95`: yes, the same code (the two queries at shifted lines).
- Related: #6915 (`BUG-D05-05`: a drug stopped as "Entered in Error" keeps its planned end; another cause).
- The planned separate prescribing module (CARLOS Rx) must not copy this: a deleted prescription is left out by the one service that every graph and list reads, and a stopped one is shown as stopped.
