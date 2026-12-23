# Rx: a renewal drops "Hide from CPP", and no chart says that drugs are hidden

> **Draft, not filed.** Priority: medium. For: `carlos-emr/carlos`. Group: no repair of its own: any time, or together with a change nearby. Text checked by a second reader.

## What happens
"Hide from CPP" keeps a drug out of the "Medications" box of the chart. When the drug is renewed, the mark is lost and the drug shows up in the chart again. The prescriber has to hide it after every renewal. The other way round, neither chart says that drugs are hidden. A reader cannot know that the list is not complete.

## Steps to reproduce
1. In Rx of a FAKE patient with atorvastatin 40 mg, tick "Hide from CPP" for this drug (the last box of the row).
2. Look at "Medications" in the legacy chart and in ChartSpace.
3. Renew the drug with "ReRx" and "Stage Medication", and save. Look at the charts again.

## Expected
The charts say how many drugs are hidden. After the renewal the drug is still hidden, or the prescriber is asked.

## Actual
- Step 2: the drug is missing in both charts without a word.
- Step 3: the new row is stored without the mark, and the drug is back in both charts.
- A change of the long-term switch keeps the mark.

## Cause
- The copy for a renewal takes over many fields and names the two that it leaves out on purpose. The hide mark is not copied and not named: [`RxPrescriptionData.java:338-357`](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/prescript/data/RxPrescriptionData.java#L338-L357), [`RxPrescriptionData.java:400-423`](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/prescript/data/RxPrescriptionData.java#L400-L423).
- Both charts pass over a hidden drug and do not count it: [`EctDisplayRx2Action.java:89-94`](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/encounter/pageUtil/EctDisplayRx2Action.java#L89-L94), [`MedicationBlockLoader.java:90-99`](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/chartspace/MedicationBlockLoader.java#L90-L99).
- The box is also open for users who may only read prescriptions; the server then refuses the change (read in the code, not run): [`ListDrugs.jsp:419-428`](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/ListDrugs.jsp#L419-L428).

## Acceptance criteria
- [ ] A renewal keeps the mark. Unchanged: a reprint and the long-term switch keep it.
- [ ] Both charts say, for example, "1 medication hidden" when a current drug is hidden. The text leads to Rx for users who may open it.
- [ ] Users who may not change prescriptions cannot tick the box.
- [ ] `scripts/rx-cpp-visibility-playwright-checks.js` gets a renewal and the text in both charts. `MedicationBlockLoaderUnitTest` covers the count.

## Context
- Checked on: `release/2026.08` at `32c5f4f151`, installed from its Debian packages on Ubuntu 26.04 with synthetic data.
- Also on `develop` at `01eeb01d95`: yes, the same code.
- Related: #5169 (decided which fields a renewal leaves out; this field was not part of it), #6915 (`MED1-D05-01`: the headings are shifted, so this box stands under "Location Prescribed").
- The planned separate prescribing module (CARLOS Rx) must not copy this: "not shown in the chart" belongs to the medication and survives a renewal, and every list that leaves a drug out says how many.
