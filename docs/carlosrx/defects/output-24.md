# Rx: Moving a preferred pharmacy can stop halfway, or drop one from the list, without a clear message

> **Draft, not filed.** Priority: low. For: `carlos-emr/carlos`. Group: no repair of its own: any time, or together with a change nearby. Text checked by a second reader.

## What happens
A patient's preferred pharmacies have an order, and the first one is put on new prescriptions. "Move Up" and "Move Down" change two pharmacies with two separate requests. If the second one is lost, two pharmacies have the same place, and it is not certain which one comes first. The message then speaks of a "draft" that does not exist on this page. When a patient has eleven pharmacies, "Move Down" on the tenth removes it from the list without any message.

## Steps to reproduce
1. Give a FAKE patient two preferred pharmacies. Block the second of the two requests to `/rx/managePharmacy?method=setPreferred` in the browser's developer tools and press "Move Down" on the first pharmacy.
2. Give a FAKE patient eleven preferred pharmacies and press "Move Down" on the tenth.

## Expected
A move is done completely or not at all, and the page says which. No pharmacy disappears by moving it.

## Actual
- Step 1: "The prescription request could not be completed. Your draft has been kept. Please try again." In the database both pharmacies have place 2.
- Step 2: the tenth pharmacy is gone from the list. In the database it is inactive with place 11. "Move Up" on the eleventh removes nothing.

## Cause
- Each move sends two requests, one after the other: [SelectPharmacy2.jsp 243-271](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/SelectPharmacy2.jsp#L243-L271), [SelectPharmacy2.jsp 213-241](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/SelectPharmacy2.jsp#L213-L241).
- Moving others down switches off every pharmacy that gets a place above 10: [DemographicPharmacyDaoImpl.java 118-127](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/commn/dao/DemographicPharmacyDaoImpl.java#L118-L127). Choosing a pharmacy adds it at the end without this limit, so a patient can have more than ten: [SelectPharmacy2.jsp 330](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/SelectPharmacy2.jsp#L330).
- The page uses the general message of the prescription page: [SelectPharmacy2.jsp 106-118](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/SelectPharmacy2.jsp#L106-L118).
- The same class of fault when a clinic pharmacy is deleted: it is taken from the patients one by one, not in one transaction, so a failure halfway leaves it with some of them: [RxPharmacyData.java 124-133](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/prescript/data/RxPharmacyData.java#L124-L133).

## Acceptance criteria
- [ ] A move is one request that changes both places in one transaction. After a failure the old order is unchanged, and the message says that nothing was moved.
- [ ] No move takes a pharmacy off the list. If there is a limit, it is checked when a pharmacy is added, with a message.
- [ ] Lists that already have two pharmacies at one place are shown in a fixed order and are corrected by the next move.
- [ ] Deleting a clinic pharmacy happens for all patients or for none.
- [ ] `scripts/gap-encounter-rx-pharmacy-order-playwright-checks.js` covers a lost request and eleven pharmacies. An integration test covers the transaction.

## Context
- Checked on: `release/2026.08` at `32c5f4f151`, installed from its Debian packages on Ubuntu 26.04 with synthetic data. The lost request was made in the browser. The deletion that stops halfway is read from the code.
- Also on `develop` at `01eeb01d95`: yes, the same code.
- Related: #6870 (rules for the clinic's pharmacy list; deleting a pharmacy there takes it from every patient), #6915 (item MED1-D05-04, display faults on this page).
- The planned separate prescribing module (CARLOS Rx) must not copy this: a change of the order is saved as one complete list in one transaction, and nothing is dropped without a question.
