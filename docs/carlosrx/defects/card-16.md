# Rx: Dispense Interval, Pickup Date, Protocol Reference and Comment never reach the pharmacy, and nothing says so

> **Draft, not filed.** Priority: medium. For: `carlos-emr/carlos`. Group: no repair of its own: any time, or together with a change nearby. Text checked by a second reader.

## What happens
Under "more" a card has boxes that read like orders to the pharmacy: "Dispense Interval", "Pickup Date" and "Pickup Time", "Protocol Reference" and "Comment". Whatever is entered there is stored in the chart only. It is not on the paper, not in the PDF and not in the stored copy of the prescription. The card does not say this. A prescriber who writes "every 7 days" into "Dispense Interval" may expect weekly dispensing, while the pharmacy sees only an order for the whole supply.

## Steps to reproduce
1. In Rx for a FAKE patient, add `METFORMIN 500MG` with "Take 1 tab PO daily x 30 days".
2. Open "more". Enter "FAKE every 7 days" as "Dispense Interval", a "Pickup Date" and "Pickup Time", a "Protocol Reference" and a "Comment". Fill in the refill duration and quantity and tick "Substitution Not Allowed" too.
3. Press "Save And Print" and read the paper.

## Expected
What is meant for the pharmacy is printed. For the other boxes the card says that they stay in the chart.

## Actual
The paper has the drug, the directions, "Qty:30 Repeats:0", "SUBSTITUTION NOT ALLOWED" and "Refill: Qty:30 Duration:30 Days". The five other values are missing, without a hint on the card or in the print window. The PDF and the stored copy show the same.

## Cause
- The print text of a drug has the stored directions, "SUBSTITUTION NOT ALLOWED" and the refill line, nothing else: [RxPrescriptionData.java 2104-2119](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/prescript/data/RxPrescriptionData.java#L2104-L2119).
- Paper and PDF are both made from this text: [Preview2.jsp 671-690](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/Preview2.jsp#L671-L690).
- On the card these boxes stand beside boxes that are printed, without a difference: [prescribe.jsp 488-494](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/prescribe.jsp#L488-L494), [prescribe.jsp 566-588](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/prescribe.jsp#L566-L588).
- For the comment this is a rule, at least for imported records: "Exact provider-only text", never part of the pharmacy instructions: [cds-clinical-import-contract.md 71](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/docs/cds-clinical-import-contract.md#L71). The card does not show it.

## Acceptance criteria
- [ ] It is decided for each of the five boxes whether it is an order to the pharmacy or a note for the chart.
- [ ] Orders to the pharmacy are on the paper, in the PDF, in a fax and in a reprint, with their label.
- [ ] The card marks the others as "not printed", in words.
- [ ] Unchanged: prescriptions without these values print as before. Refill line, special instruction and no-substitution stay.
- [ ] `RxPrescriptionDataFullOutLineHtmlUnitTest` covers the new lines. `scripts/rx-card-options-playwright-checks.js` fills every box and reads the preview.

## Context
- Checked on: `release/2026.08` at `32c5f4f151`, installed from its Debian packages on Ubuntu 26.04 with synthetic data. No fax was sent.
- Also on `develop` at `01eeb01d95`: yes, the same print text and the same card.
- Related: #5723 (closed; asked whether the comment can reach a pharmacy; on paper, PDF and stored copy it does not).
- The planned separate prescribing module (CARLOS Rx) must not copy this: the card shows for every field whether it goes to the pharmacy, and the prescriber sees the exact print before signing.
