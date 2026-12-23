# Consultations: importing medications changes the letter case, "2 tabs PO BID" becomes "2 Tabs Po Bid"

> **Draft, not filed.** Priority: low. For: `carlos-emr/carlos`. Group: no repair of its own: any time, or together with a change nearby. Text checked by a second reader.

## What happens
On a consultation request, "Import" can copy the patient's active medications and allergies into the letter. It gives every word a capital first letter and makes all other letters small. "METFORMIN 500MG Take 2 tabs PO BID" becomes "Metformin 500mg Take 2 Tabs Po Bid". The specialist reads directions that nobody wrote, and units and abbreviations are harder to recognize.

## Steps to reproduce
1. In Rx, prescribe for a FAKE patient metformin 500 mg "Take 2 tabs PO BID x 90 days", amlodipine 5 mg, and a custom drug "Take 10 mL PO QID". Record an allergy to penicillins.
2. Open a new consultation request. At "Current Medications" press "Import", then "Active Medications". At "Allergies" press "Import Allergies".

## Expected
The text as it stands in Rx and in Allergies.

## Actual
- "Metformin 500mg Take 2 Tabs Po Bid X 90 Days Qty:360 Repeats:0". The list that the same page can fill in by itself keeps "PO BID".
- "10 mL" becomes "10 Ml". A name in mixed letters, "amLODIPine", becomes "Amlodipine".
- The allergy "PENICILLINS" becomes "Penicillins". Its reaction stays as it was typed.

## Cause
The import passes the stored text through `WordUtils.capitalizeFully`: [`ConsultationClinicalData2Action.java:363-371`](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/encounter/oscarConsultationRequest/pageUtil/ConsultationClinicalData2Action.java#L363-L371) for medications ("Active Medications" and "Long Term Medications" share this method), [`ConsultationClinicalData2Action.java:207-209`](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/encounter/oscarConsultationRequest/pageUtil/ConsultationClinicalData2Action.java#L207-L209) for allergies.

## Acceptance criteria
- [ ] "Active Medications", "Long Term Medications" and the allergies are inserted as stored. Only line breaks become spaces.
- [ ] The order of the entries and one entry per line stay as they are.
- [ ] `scripts/consultation-chart-import-playwright-checks.js` compares the inserted text with the stored text letter by letter, with "PO BID", "mL" and a name in mixed letters. Today it ignores the difference between capital and small letters.

## Context
- Checked on: `release/2026.08` at `32c5f4f151`, installed from its Debian packages on Ubuntu 26.04 with synthetic data.
- Also on `develop` at `01eeb01d95`: yes, the same methods at shifted lines.
- Related: #6933 (`W3B-D15-03`: the same import leaves out long-term drugs past their end date).
- The planned separate prescribing module (CARLOS Rx) must not copy this: directions are handed on exactly as they were written; no page changes their letters.
