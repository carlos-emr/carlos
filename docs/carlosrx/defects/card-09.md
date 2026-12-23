# Rx: An indication typed on the card is dropped unless picked from the list, and clearing it keeps the old one

> **Draft, not filed.** Priority: medium. For: `carlos-emr/carlos`. Group: no repair of its own: any time, or together with a change nearby. Text checked by a second reader.

## What happens
The card has a box for the indication. Text that is typed but not picked from the suggestions is thrown away at Save without a message. A diagnosis that was picked by mistake cannot be taken back: when the text is cleared or changed, the old code is still stored. A renewal takes over the old diagnosis but shows an empty box, and a new choice is stored beside the old one. Diagnoses in the chart and in exports can therefore be missing or wrong.

## Steps to reproduce
1. In Rx for a FAKE patient, add `RAMIPRIL 10MG`. Type "FAKE high blood pressure" in "Indication", do not pick anything, and save.
2. Add `METFORMIN 500MG`. Type "diabetes" and pick "DIABETES IN PREG-UNSPEC (64800)". Clear the box again and save.
3. Tick "ReRx" for that drug and press "Stage Medication". Look at the box, then type "hypertension", pick "BENIGN HYPERTENSION (4011)" and save.

## Expected
1. The page says that the text is not a known diagnosis, or stores it as text.
2. No diagnosis is stored.
3. The card shows the diagnosis that is carried over, and a new choice can replace it.

## Actual
1. Saved without a message. No indication is stored.
2. Diagnosis 64800 is stored, without a message.
3. The box is empty. After saving, the new row has both diagnoses, 64800 and 4011.

## Cause
- The code is kept in a hidden field that is written only when a suggestion is picked. Typing or clearing never touches it: [prescribe.jsp 332-333](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/prescribe.jsp#L332-L333), [prescribe.jsp 755-759](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/prescribe.jsp#L755-L759).
- Save reads the hidden code only, never the text: [RxWriteScript2Action.java 1944-1947](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/prescript/pageUtil/RxWriteScript2Action.java#L1944-L1947).
- A renewal copies the old diagnoses at Save and adds the new one: [RxWriteScript2Action.java 2913-2922](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/prescript/pageUtil/RxWriteScript2Action.java#L2913-L2922), [DrugDaoImpl.java 151-158](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/commn/dao/DrugDaoImpl.java#L151-L158). The card itself has no text for them.
- The established CDS export sends only the first one, which is the old one (read in the code, not run): [DemographicExportAction42Action.java 1833-1836](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/demographic/pageUtil/DemographicExportAction42Action.java#L1833-L1836).

## Acceptance criteria
- [ ] Typed text that matches no picked diagnosis is never dropped silently. Save refuses it with a message at the box, or stores it as text.
- [ ] Changing or clearing the text also removes the picked code.
- [ ] A renewal card shows the diagnoses it will take over, and each can be removed or replaced before saving.
- [ ] The export sends the diagnosis that is current for the prescription.
- [ ] Unchanged: a picked diagnosis is stored with its code, and a renewal that is not touched keeps its diagnoses.
- [ ] A browser check stores an indication from the card (there is none today): `scripts/rx-indication-actions-playwright-checks.js` gets the three cases above. `RxWriteScript2ActionWriteIsolationUnitTest` still passes.

## Context
- Checked on: `release/2026.08` at `32c5f4f151`, installed from its Debian packages on Ubuntu 26.04 with synthetic data.
- Also on `develop` at `01eeb01d95`: yes, the same in the page; the server lines moved.
- Related: #6915 (other faults of the prescription draft; this one is not in its list).
- The planned separate prescribing module (CARLOS Rx) must not copy this: an indication is one value (code with text, or text alone), it is always visible on the card, and what the card shows is what is stored.
