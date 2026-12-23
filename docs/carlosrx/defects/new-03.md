# Rx: A drug of a merged chart can only be renewed through its old chart, where other allergies are missing

> **Draft, not filed.** Priority: medium. For: `carlos-emr/carlos`. Group: no repair of its own: any time, or together with a change nearby. Text not yet checked by a second reader.

## What happens
An administrator can merge two charts of the same person. The medication list of the remaining chart then also shows the drugs that were written in the old chart, with the same controls as every other drug. But "ReRx", "Del", "Discon" and the Long Term switch are refused for them, and the message only says to try again. The name of such a drug does work: it opens the old chart. "Represcribe" there continues on the prescribing page of the old chart. That page does not know the allergies and medications that were recorded in the remaining chart. A new prescription is then checked against an incomplete allergy list and stored in the chart that should no longer be used.

## Steps to reproduce
1. On a disposable installation, take two charts of one FAKE patient. Chart A has an allergy to penicillin. Chart B has a current long-term drug, for example `RAMIPRIL 5MG`.
2. In Administration, under "Merge Patient Records", merge chart B into chart A.
3. Open Rx for chart A. The drug of chart B is in the list.
4. Tick "ReRx" on this drug. Then press "Discon" and "Del" on it. Then press "Represcribe Long Term Meds".
5. Click the name of the drug and press "Represcribe". Look at the allergies on the page that follows, and add amoxicillin.

## Expected
One person has one medication list and one allergy list. Every control works for a drug of the merged chart, the new prescription belongs to chart A, and it is compared with the allergies of both charts.

## Actual
Read in the code:
- Step 4: the server refuses each request (status 403). The tick is taken off again with "The prescription request could not be completed. Your draft has been kept. Please try again." "Del" answers "The prescription could not be deleted. It is still on the patient's profile. Please try again." One long-term drug of chart B is enough to stop "Represcribe Long Term Meds" for the drugs of chart A too.
- Step 5: the page belongs to chart B. It shows only the drugs and allergies stored in chart B, so amoxicillin gets no allergy warning.

## Cause
The list is read for the open chart and for every chart that was merged into it:
https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/commn/dao/DrugMergedDemographicDaoImpl.java#L75-L85

The controls accept only a drug that is stored in the open chart itself (tick, stop and delete, long-term drugs):
https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/prescript/pageUtil/RxWriteScript2Action.java#L3340-L3345
https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/prescript/pageUtil/RxDeleteRx2Action.java#L514-L522
https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/prescript/pageUtil/RxRePrescribe2Action.java#L736-L743

The links of the list carry the number of the chart in which the drug is stored, and "Represcribe" goes on with that number:
https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/ListDrugs.jsp#L337
https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/StaticScript2.jsp#L264-L265

Merged data are added in one direction only. The remaining chart sees the old one; the old chart does not see the remaining one:
https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/commn/dao/DemographicDaoImpl.java#L347-L361
https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/commn/dao/AllergyMergedDemographicDaoImpl.java#L57-L68

## Acceptance criteria
- [ ] Every link and control on a drug of a merged chart works for the chart that is open. None of them opens the old chart for prescribing.
- [ ] "ReRx", "Represcribe" and "Represcribe Long Term Meds" create a card for such a drug. The new prescription is stored in the open chart, and the old entry then counts as renewed, so the drug is not listed twice.
- [ ] "Discon", "Del" and the Long Term switch work for such a drug too.
- [ ] One drug that cannot be renewed does not stop the others. The message names it.
- [ ] Opening Rx for a chart that was merged into another one leads to the remaining chart, or says that this chart was merged and with which one.
- [ ] Unchanged: a request for a drug of a patient whose chart is not merged into the open one is refused. After the merge is undone, each chart works with its own drugs only.
- [ ] `scripts/demographic-merge-clinical-history-playwright-checks.js`, which already compares the lists of merged charts, also uses these controls and the allergy check. `RxRePrescribe2ActionUnitTest` covers a drug of a merged chart.

## Context
- Read in the code of `release/2026.08` at `32c5f4f151`, not run.
- Also on `develop` at `01eeb01d95`: yes, the same rules and links.
- Related: #6918 (item `BUG-D07-02`, done: the list showed the drugs of merged charts two or three times).
- The planned separate prescribing module (CARLOS Rx) must not copy this: the merged charts of one person are one medication list and one allergy list, and everything new is written to the remaining chart.
