# Drug search: a name shared by several products can stand for a withdrawn one, although others are still sold

> **Draft, not filed.** Priority: medium. For: `carlos-emr/drugref2026`. Group: [repair 16](README.md#repair-16). Text checked by a second reader.

## What happens
Several products can have exactly the same name. The drug name box shows such a name once, and behind it is the product that the database returns first, even one that was cancelled years ago. "CITALOPRAM 20MG" is an example: choosing it puts a product on the card that was cancelled in 2017, although three marketed products have the same name. Those three cannot be chosen. The price and the limited use codes belong to the product, so the card can lose them too.

Two related answers of the drug service are wrong as well:

- An entry for a generic drug, such as "RAMIPRIL 10MG CAPSULE", counts as withdrawn when the oldest product of its group is, although others are still sold. The list does not show this yet (there is a separate ticket).
- A DIN that the catalogue does not know is answered like that of a marketed product, so the card shows nothing where it should say that the status is not known.

## Steps to reproduce
1. Open the Rx page of a synthetic test patient, type `citalopram 20` and choose `CITALOPRAM 20MG`, the entry without a maker's name.
2. Do the same with `celecoxib 200` and `CELECOXIB 200MG`, then with `AURO-CELECOXIB 200MG`.
3. Save any drug for the patient and set its DIN in the test database (`drugs.regional_identifier`) to `99999999`. Open Rx again, tick "ReRx" beside the drug and press "Stage Medication".

## Expected
The entry stands for a marketed product when there is one. For an unknown DIN the card says so.

## Actual
- Step 1: "Inactive Drug Since: 2017-09-01".
- Step 2: `CELECOXIB 200MG` is "Inactive Drug Since: 2016-01-28" and has no price and no limited use codes. `AURO-CELECOXIB 200MG` has both.
- Step 3: the status line of the card is empty, as for a marketed product.

In the installed catalogue 370 searchable names belong to marketed and withdrawn products alike. For 150 of them the search offered a withdrawn one, among them GABAPENTIN 300MG and AMLODIPINE 5MG. The order among equal names is not defined, so another system can show other examples.

## Cause
The query orders by name only, and the removal of double names keeps the first row:
https://github.com/carlos-emr/drugref2026/blob/a8d500ad3166153a499d2b42995681566e93aaa5/src/main/java/io/github/carlos_emr/drugref2026/ca/dpd/TablesDao.java#L986-L1006

A generic entry takes the status of the product with the oldest update date (the second block is repeated in lines 1094 to 1104). 2,715 of 23,614 generic entries are wrong because of this:
https://github.com/carlos-emr/drugref2026/blob/a8d500ad3166153a499d2b42995681566e93aaa5/src/main/java/io/github/carlos_emr/drugref2026/ca/dpd/TablesDao.java#L903-L915
https://github.com/carlos-emr/drugref2026/blob/a8d500ad3166153a499d2b42995681566e93aaa5/src/main/java/io/github/carlos_emr/drugref2026/ca/dpd/TablesDao.java#L1066-L1076

For a single DIN an empty answer means "still sold" and "not known", and CARLOS shows nothing for both:
https://github.com/carlos-emr/drugref2026/blob/a8d500ad3166153a499d2b42995681566e93aaa5/src/main/java/io/github/carlos_emr/drugref2026/ca/dpd/TablesDao.java#L1693-L1727
https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/prescript/pageUtil/RxSearchDrug2Action.java#L240-L248

## Acceptance criteria
- [ ] When several products have the same name, the entry stands for a marketed one if there is one.
- [ ] A generic entry counts as withdrawn only when no product of its group is marketed.
- [ ] The service answers an unknown DIN as unknown, and the card says so in words. CARLOS and the service keep working together while only one of them is updated.
- [ ] Unchanged: a name whose products are all withdrawn can still be chosen, and the card shows its date.
- [ ] Unchanged: the status line stays empty for a marketed product and for a custom drug without a DIN, and a failed request still says "Drug status could not be checked".
- [ ] `InactiveDateTest` covers two products with one name, a generic group with a withdrawn and a marketed product, and an unknown DIN (today it expects an empty list for that). In CARLOS, `RxInactiveDateUnitTest` and `scripts/inactive-drug-status.test.js` cover the unknown DIN.

## Context
- Checked on: `release/2026.08` of CARLOS EMR at `32c5f4f151`, installed from its Debian packages on Ubuntu 26.04 with synthetic data, with version `1.0.2` of the drug service. The 370 names were asked through the page's own search; the generic entries were counted in the database.
- Also on `develop` of CARLOS at `01eeb01d95`: yes, the same lines. The drug service was read at `a8d500ad31`.
- Related: carlos-emr/drugref2026#39 (the list of withdrawn products is not refreshed after an update), carlos-emr/carlos#5182 (closed; about withdrawn products in the search).
- The planned separate prescribing module (CARLOS Rx) must not copy this: an entry that stands for several products takes a marketed one or lets the prescriber choose, and "unknown" is an answer of its own.
