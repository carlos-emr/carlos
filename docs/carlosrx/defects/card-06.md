# Rx: A renewal silently carries over status, pick-up date and outside provider of the old prescription

> **Draft, not filed.** Priority: medium. For: `carlos-emr/carlos`. Group: no repair of its own: any time, or together with a change nearby. Text checked by a second reader.

## What happens
"ReRx" copies nearly everything from the old prescription, also values that belonged to that one occasion: the status, the pick-up date and time, the last refill date and the outside provider. They sit behind "more", which stays closed, and nothing on the card says that they are there. A new prescription written today can so be stored as "Completed", with a pick-up date of last year, and as prescribed by somebody else. The medication list then shows it in the colour for "Prescribed by an outside provider".

## Steps to reproduce
1. Open Rx for a FAKE patient and add a drug. Open "more" and enter an outside provider with name and number, a last refill date, a pick-up date in the past and the status "Completed" (the list without a label beside "eTreatment Type"). Save.
2. Tick "ReRx" for this drug and press "Stage Medication".
3. Look at the card without opening "more". Press "Save".
4. Look at the new row in the medication list. To see the other values, tick "ReRx" for the new row, press "Stage Medication" again and open "more".

## Expected
A new prescription starts as today's prescription of the person who writes it. A value that is copied from the old one can be seen on the card before saving.

## Actual
The new prescription has the status Completed, the old pick-up date and time, the old last refill date and the outside provider with name and number. The list shows it in purple. The card named none of these values.

## Cause
- The copy takes them all: [RxPrescriptionData.java 378](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/prescript/data/RxPrescriptionData.java#L378), [RxPrescriptionData.java 405-412](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/prescript/data/RxPrescriptionData.java#L405-L412). The rule in its comment is that a renewal takes over what was on the old card, with two exceptions decided in #5169, the Comment and the Non-Authoritative tick: [RxPrescriptionData.java 341-350](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/prescript/data/RxPrescriptionData.java#L341-L350). The fields above were not discussed there, although the reason for the Comment (it belongs to one occasion) fits them too.
- The card puts these fields into the closed part and gives no sign that they are filled: [prescribe.jsp 476](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/prescribe.jsp#L476), [prescribe.jsp 497-516](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/prescribe.jsp#L497-L516), [prescribe.jsp 559-560](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/prescribe.jsp#L559-L560), [prescribe.jsp 578-584](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/prescribe.jsp#L578-L584), [prescribe.jsp 599-608](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/prescribe.jsp#L599-L608).
- The REST renewal clears the outside provider, so the two ways to renew disagree: [RxWebService.java 715-716](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/webserv/rest/RxWebService.java#L715-L716).
- The CDS export writes the stored outside provider as the prescriber (read in the code, not run): [DemographicExportAction42Action.java 1881-1888](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/demographic/pageUtil/DemographicExportAction42Action.java#L1881-L1888).

## Acceptance criteria
- [ ] A clinical decision is written down for each copied field: status, pick-up date and time, last refill date, outside provider, treatment type, protocol, dispense interval.
- [ ] Fields that belong to one occasion start empty on a renewal.
- [ ] A copied value that stays is visible on the card without opening "more".
- [ ] The page and the REST renewal follow the same rule.
- [ ] Unchanged: drug, directions, dose line, quantity, repeats, special instruction, Long Term and indications are carried over; Comment and Non-Authoritative are not.
- [ ] `scripts/rx-renewal-fields-playwright-checks.js` expects today's copying of the outside provider, last refill date, pick-up date and status. It is changed to the decision, and a new step reads the closed card. `RxPrescriptionDataRenewalDefaultsUnitTest` gets one case for each field.

## Context
- Checked on: `release/2026.08` at `32c5f4f151`, installed from its Debian packages on Ubuntu 26.04 with synthetic data.
- Also on `develop` at `01eeb01d95`: yes, the same rule.
- Related: the ticket [output-22](output-22.md) ("A renewal prints an old refill line and 'SUBSTITUTION NOT ALLOWED' that the card does not show") covers the copied values that are printed. #5169 and #5056 (closed; decided Comment and Non-Authoritative).
- The planned separate prescribing module (CARLOS Rx) must not copy this: a renewal starts with today's date and prescriber, takes over only a written list of fields, and shows each one it took over on the card.
