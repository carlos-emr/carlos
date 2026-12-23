# Rx: a diabetes diagnosis coded in ICHPPC is offered and saved as "SMALLPOX", the reason for a drug

> **Draft, not filed.** Priority: medium. For: `carlos-emr/carlos`. Group: [repair 15](README.md#repair-15). Text checked by a second reader.

## What happens
In the medication list, "+" in the column "Reason" opens a window to record why a drug is taken. The window offers the patient's diagnoses from the disease registry. It reads every code as an ICD-9 code, although the registry also offers the code system ICHPPC. The two systems use the same numbers for different diseases. So diabetes from the registry is offered as "SMALLPOX", and a click and "Save" file smallpox as the reason for the drug. The quick list that comes with CARLOS adds diagnoses in ICHPPC with one click, so this can happen without choosing a code system.

## Steps to reproduce
1. In the disease registry of a FAKE patient, choose the coding system `ichppccode`, enter `050` and press "Add". The registry shows "Diabetes Mellitus, NIDDM, IDDM".
2. In Rx, prescribe metformin and save. Click "+" in the column "Reason" of this drug.
3. Under "Patient Dx Registry", click the entry with `050` and press "Save". Load Rx again.

A second way: in step 1 click "add" beside "Arthritis NEC/Diff Conn Tiss Dis" in the quick list "List1".

## Expected
The window offers "050 - Diabetes Mellitus", and this diagnosis is saved with its own code system.

## Actual
The window offers "050 - SMALLPOX*". The reason is stored as ICD-9 `050`. The medication list shows "SMA..." with "SMALLPOX*" in the tooltip. In the same way arthritis becomes "CA IN SITU RESPIRATORY*", a cancer.

A diagnosis with the ICD-10 code E11 is offered as "E11 - N/A" and refused with "Code must be valid". The registry offers ICD-10 only when a clinic adds it to `dxResearch_coding_sys`.

## Cause
- The window looks up every registry code in ICD-9 and passes on only the number: [`SelectReason.jsp:205-217`](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/SelectReason.jsp#L205-L217).
- The only code system that can be chosen in the window is "icd9": [`dxJSONCodeSearch.jsp:73-76`](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/oscarResearch/oscarDxResearch/dxJSONCodeSearch.jsp#L73-L76). The registry offers two by default: [`carlos.properties:187`](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/resources/carlos.properties#L187).
- The save looks the code up in ICD-9 only: [`RxReason2Action.java:194-198`](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/prescript/pageUtil/RxReason2Action.java#L194-L198).
- In the supplied data 333 of the 440 ICHPPC numbers also exist in ICD-9, nearly always for another disease.

## Acceptance criteria
- [ ] Every active registry diagnosis is offered with the text of its own code system and is saved with that system.
- [ ] The medication list and the window with the details of the drug show the text of the saved diagnosis.
- [ ] A code that does not exist in its system is still refused. ICD-9 indications work as before.
- [ ] It is decided what happens to reasons that were already saved from such a diagnosis. They cannot be told apart by the code alone.
- [ ] `scripts/rx-indication-patient-registry-playwright-checks.js` gets a diagnosis with the ICHPPC code `050` and one in ICD-10.

## Context
- Checked on: `release/2026.08` at `32c5f4f151`, installed from its Debian packages on Ubuntu 26.04 with synthetic data. The ICD-10 diagnosis was written into the database.
- Also on `develop` at `01eeb01d95`: yes, the same lookups and the same default setting.
- Related: none found.
- The planned separate prescribing module (CARLOS Rx) must not copy this: a diagnosis always travels with its code system and its text, and what is offered is exactly what is saved.
