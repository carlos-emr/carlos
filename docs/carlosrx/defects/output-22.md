# Rx: A renewal prints an old refill line and "SUBSTITUTION NOT ALLOWED" that the card does not show

> **Draft, not filed.** Priority: medium. For: `carlos-emr/carlos`. Group: [repair 9](README.md#repair-9). Text checked by a second reader.

## What happens
When a drug is renewed with "ReRx", values of the old prescription are copied into fields that are hidden behind "more": refill duration, refill quantity and "no substitution". The card looks like a simple renewal. The paper then has two extra lines, for example "SUBSTITUTION NOT ALLOWED" and "Refill: Qty:15 Duration:15 Days", next to "Qty:30 Repeats:0". The prescriber did not decide this today and did not see it. The pharmacy gets two different statements about the quantity, and the patient may have to pay more for a brand product.

## Steps to reproduce
1. Open Rx for a FAKE patient. Prescribe a drug with 30 days and 30 tablets. Press "more", enter 15 as "Duration" and 15 as "Quantity" of the refill, tick "Substitution Not Allowed" and press "Save".
2. In the medication list, tick "ReRx" for this drug and press "Stage Medication". Do not open "more". Read the card.
3. Press "Save And Print" and read the prescription.

## Expected
Everything that will be printed can be seen on the card before saving. Values that were copied from the old prescription are marked as copied.

## Actual
The card shows neither of the two. The prescription has "Qty:30 Repeats:0", "SUBSTITUTION NOT ALLOWED" and "Refill: Qty:15 Duration:15 Days". A drug without these old values prints none of the extra lines.

## Cause
- The renewal copies the values: [RxPrescriptionData.java 379](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/prescript/data/RxPrescriptionData.java#L379), [RxPrescriptionData.java 415-416](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/prescript/data/RxPrescriptionData.java#L415-L416).
- The card keeps them in a closed part: [prescribe.jsp 476-490](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/prescribe.jsp#L476-L490), [prescribe.jsp 550](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/prescribe.jsp#L550).
- The printed text adds a line for each value that is not empty: [RxPrescriptionData.java 2104-2118](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/prescript/data/RxPrescriptionData.java#L2104-L2118).

## Acceptance criteria
- [ ] The card shows, without opening "more", every value that will be printed: refill quantity and duration, and "no substitution".
- [ ] After "ReRx", copied values are marked as copied from the old prescription and can be removed with one click. A removed value is not printed.
- [ ] A new drug without these values prints as today, and values entered on purpose are still printed.
- [ ] `scripts/rx-renewal-fields-playwright-checks.js` compares what the closed card shows with the text of the prescription.

## Context
- Checked on: `release/2026.08` at `32c5f4f151`, installed from its Debian packages on Ubuntu 26.04 with synthetic data.
- Also on `develop` at `01eeb01d95`: yes, the same code.
- Related: #6915 (item W2B-D05-02: refill values that the user has cleared are kept and printed. Here nobody sees that they are there), and the ticket [card-06](card-06.md) ("A renewal silently carries over status, pick-up date and outside provider of the old prescription") (copied values that are stored but not printed).
- The planned separate prescribing module (CARLOS Rx) must not copy this: the card shows the exact text that will be printed, and a renewal marks every value it took from the old prescription.
