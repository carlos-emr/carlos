# Rx: A prescription without a readable length ends the day it starts, so interaction warnings stop the next day

> **Draft, not filed.** Priority: high. For: `carlos-emr/carlos`. Group: [repair 4](README.md#repair-4). Text checked by a second reader.

## What happens
Many ordinary prescriptions give no length: "as needed", "as directed", or a quantity written with its unit ("30 caps"). CARLOS then stores the start day as the end day, and the card does not say so. From the next day the drug counts as expired unless Long Term is "Yes". It is gone from "Active", from the printed chart and from decision support, and a new drug that interacts with it is added without a warning.

## Steps to reproduce
1. Open Rx for a FAKE patient. Add `RAMIPRIL 10MG` with "Take 1 cap PO daily" and quantity `30`. Save.
2. Do the same with quantity `30 caps`.
3. Add `WARFARIN 5MG`, "Take as directed by INR", quantity `100`. Leave Long Term alone and save.
4. Add `IBUPROFEN 400MG` on the same day and look at its card. Remove the card with its X.
5. Wait three days (or, in a test database, move `rx_date`, `written_date` and `end_date` of the warfarin row back by three days). Add `IBUPROFEN 400MG` again.

## Expected
A length that is not known is asked for, or stored as unknown. A drug with an unknown end stays current until it is stopped.

## Actual
| Prescription (start 23 December) | Length on the card | Stored end |
| --- | --- | --- |
| "Take 1 cap PO daily", quantity `30` | 30 D | 22 January |
| "Take 1 cap PO daily", quantity `30 caps` | empty | 23 December |
| "Take 1 tab PO Q6H PRN", 30 tablets | empty | 23 December |
| Salbutamol inhaler "Inhale 2 puffs QID PRN", 1 inhaler | empty | 23 December |

On the first day the ibuprofen card says "Moderate interaction: WARFARIN". Three days later it says nothing, and warfarin is listed as expired. With an end date in the future the warning is back. With Long Term "Yes" it stays.

## Cause
- No length is worked out for an as-needed order, a quantity with a unit, or directions without a dose: [RxWriteScript2Action.java 1451-1454](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/prescript/pageUtil/RxWriteScript2Action.java#L1451-L1454). That part is on purpose (#6424).
- Saving then counts an empty length as 0 days: [RxPrescriptionData.java 1636-1655](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/prescript/data/RxPrescriptionData.java#L1636-L1655), [RxUtil.java 932-935](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/prescript/util/RxUtil.java#L932-L935). Only a favourite asks for an end date: [RxPrescriptionData.java 1610-1613](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/prescript/data/RxPrescriptionData.java#L1610-L1613).
- A drug is current only up to its end date, or when it is long term: [RxPrescriptionData.java 1579-1598](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/prescript/data/RxPrescriptionData.java#L1579-L1598). The interaction check, decision support and the chart print ask only for current drugs: [RxInteractionWarnings2Action.java 119-124](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/prescript/pageUtil/RxInteractionWarnings2Action.java#L119-L124), [DSDemographicAccess.java 328-333](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/decisionSupport/model/DSDemographicAccess.java#L328-L333), [CaseManagementPrintPdf.java 499-503](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/casemgmt/service/CaseManagementPrintPdf.java#L499-L503).
- Storing no end is not enough: a drug without an end date is not current either: [RxPrescriptionData.java 1586-1597](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/prescript/data/RxPrescriptionData.java#L1586-L1597), [Drug.java 1311-1327](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/commn/model/Drug.java#L1311-L1327).

## Acceptance criteria
- [ ] Saving a prescription whose length cannot be worked out never stores the start day as its end. Either the card asks for a length or an end date first, or the end is stored as unknown.
- [ ] A drug with an unknown end counts as current in the "Active" list, the interaction check, decision support, the printed chart and the consultation request, until it is stopped.
- [ ] The card tells the prescriber that no end is known.
- [ ] Unchanged: a written length, a length worked out from a plain quantity, repeats, "Long Term", the end date of a favourite, and the empty length of as-needed orders (#6424).
- [ ] It is decided what happens to prescriptions that are already stored with the start day as their end and no length.
- [ ] `RxWriteScript2ActionCardCorrectionUnitTest` asserts the stored end for the four prescriptions above. Its case "1/0 weeks" expects the start day as the end today and changes with the decision. `RxInteractionWarnings2ActionUnitTest` asserts that such a drug still gives its warning three days later.

## Context
- Checked on: `release/2026.08` at `32c5f4f151`, installed from its Debian packages on Ubuntu 26.04 with synthetic data. "Three days later" was made by moving the dates back in the database. Decision support, the printed chart and a drug without an end date were read in the code, not run.
- Also on `develop` at `01eeb01d95`: yes, the same rules; some lines moved.
- Related: #6424 (merged; made the length empty for a quantity with a unit and for as-needed orders), #6933 (item `W3B-D15-03`: the consultation request leaves out long-term drugs after their end date), #6915 (item `MED1-D05-03`: repeats switch Long Term on, which hides this fault; best changed together). The ticket [list-03](list-03.md) ("eForms: medication fields leave out current drugs and list finished courses") covers the same end date in eForms.
- The planned separate prescribing module (CARLOS Rx) must not copy this: a length that is not known is stored as unknown, and the drug stays current and is checked until it is stopped or its end is known.
