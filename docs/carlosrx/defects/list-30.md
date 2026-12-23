# Flowsheets: a click on a linked drug opens an empty window, and drug names are cut after nine letters

> **Draft, not filed.** Priority: low. For: `carlos-emr/carlos`. Group: no repair of its own: any time, or together with a change nearby. Text checked by a second reader.

## What happens
A flowsheet lists the drugs that are linked to it, for example ramipril on the diabetes flowsheet. The entry reacts to a click like the measurements beside it, but it opens an empty window. In the side box "Current Patients Rx List" only the first nine letters of each drug are shown: "- METFORMIN...", "- amLODIPin...". Strength and directions can only be seen with the mouse pointer on the name, and not at all on paper.

## Steps to reproduce
1. Use a FAKE patient with diabetes (ICD-9 `250`) in the disease registry and with metformin 500 mg and amlodipine 5 mg as current drugs.
2. In the chart, open "Diabetes Flowsheet" under "Measurements" and look at "Current Patients Rx List".
3. Click one drug in this box. This links the drug to the flowsheet. Then click its entry, a box with the name and the date, at the end of the flowsheet.

## Expected
The full name with strength. The entry opens the record of the drug, or cannot be clicked.

## Actual
Cut names. A new empty window.

## Cause
- The entry opens a window with an empty address: [`TemplateFlowSheetPage.jspf:1032-1036`](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/encounter/oscarMeasurements/TemplateFlowSheetPage.jspf#L1032-L1036). The page for printing has the same line: [`TemplateFlowSheetPrint.jsp:958-959`](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/encounter/oscarMeasurements/TemplateFlowSheetPrint.jsp#L958-L959).
- The text is cut to 12 characters, three of them dots: [`TemplateFlowSheetPage.jspf:638-650`](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/encounter/oscarMeasurements/TemplateFlowSheetPage.jspf#L638-L650). The allergy list below does the same: [`TemplateFlowSheetPage.jspf:682-684`](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/encounter/oscarMeasurements/TemplateFlowSheetPage.jspf#L682-L684).

## Acceptance criteria
- [ ] The entry of a linked drug opens the details of this drug, or it does not look like a link and does not react to a click.
- [ ] Drug and allergy names are shown in full and may break into a second line. Strength is always visible, also in print.
- [ ] A click on a drug in the side box still links it to the flowsheet, and linked drugs stay marked in yellow.
- [ ] `scripts/flowsheet-dx-drug-links-playwright-checks.js` clicks a linked drug and reads the names.

## Context
- Checked on: `release/2026.08` at `32c5f4f151`, installed from its Debian packages on Ubuntu 26.04 with synthetic data.
- Also on `develop` at `01eeb01d95`: yes, the same lines.
- Related: none found.
- The planned separate prescribing module (CARLOS Rx) must not copy this: a drug name is never cut without a way to read it, and an entry that can be clicked leads to the record of the drug.
