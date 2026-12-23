# Rx: "Refill Duration" is printed on the prescription but ignored when the end date is worked out

> **Draft, not filed.** Priority: low. For: `carlos-emr/carlos`. Group: [repair 4](README.md#repair-4). Text checked by a second reader.

## What happens
A prescription can say that a repeat is longer than the first supply, for example 30 days first and then two repeats of 90 days. CARLOS prints this, but works out the end as if every repeat had the length of the first supply. So the drug counts as finished months before the supply ends. Unless Long Term is "Yes", it then moves from "Active" to "Expired", and new drugs are no longer checked against it, while the patient still takes it. This is seldom met today, because typing repeats also sets Long Term to "Yes" (see Related); hence the low priority.

## Steps to reproduce
1. In Rx for a FAKE patient, add `WARFARIN 5MG` with "Take 1 tab PO daily x 30 days" and 2 repeats. Set Long Term to "No".
2. Open "more" and enter `90` as the duration and `90` as the quantity in the line "Refill".
3. Save on 23 December 2026 and look at the end date in the details of the drug.
4. To see day 120 on a test system, move the dates of this prescription 120 days back in the database. Open Rx again, look at the views "Active" and "Expired", and add `IBUPROFEN 400MG`.

## Expected
The end is after 30 + 90 + 90 = 210 days, 21 July 2027. On day 120 the drug is under "Active", and ibuprofen gives the interaction warning.

## Actual
The end is after 90 days, 23 March 2027. The paper says "Qty:30 Repeats:2" and "Refill: Qty:90 Duration:90 Days". On day 120 the list shows 0 days left, the drug is under "Expired" only, and the ibuprofen card shows no interaction. With the end date corrected to 210 days in the database, it is under "Active" and the card says "Moderate interaction: WARFARIN".

## Cause
- The length of the first supply is multiplied by 1 + repeats, and the refill duration is never read: [RxPrescriptionData.java 1645-1647](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/prescript/data/RxPrescriptionData.java#L1645-L1647).
- The renewal of imported drugs through the REST interface has the right rule, in the code and in its document (read, not run): [RxWebService.java 729-742](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/webserv/rest/RxWebService.java#L729-L742), [prescription-api-failure-recovery.md 134](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/docs/prescription-api-failure-recovery.md#L134).

## Acceptance criteria
- [ ] With a refill duration the end is start + first supply + repeats x refill duration. Without one it stays as today.
- [ ] The card, the list, a renewal and the REST interface use the same rule.
- [ ] The card says next to the refill duration how it is used.
- [ ] Unchanged: prescriptions without repeats, long-term drugs, favourites with their own end date, and end dates that are already stored.
- [ ] `RxWriteScript2ActionCardCorrectionUnitTest` asserts the stored end for 30 days with 2 repeats, with and without a refill duration of 90.

## Context
- Checked on: `release/2026.08` at `32c5f4f151`, installed from its Debian packages on Ubuntu 26.04 with synthetic data.
- Also on `develop` at `01eeb01d95`: yes, the same rule at shifted lines.
- Related: #6915 (item `MED1-D05-03`: typing repeats switches Long Term on by itself. Such a drug stays listed after its end date, which hides this fault).
- The planned separate prescribing module (CARLOS Rx) must not copy this: the end date is worked out in one place from the first supply, the repeats and their length, and the card shows it.
