# Rx: Ontario drug prices appear in every province without a label, and a failed coverage file goes unnoticed

> **Draft, not filed.** Priority: medium. For: `carlos-emr/carlos`. Group: [repair 16](README.md#repair-16). Text checked by a second reader.

## What happens
Beside the quantity on a prescription card CARLOS shows a price such as "$49.80/30". It comes from the coverage file of the Ontario drug programme, but the card does not say so. Clinics in other provinces are asked for the price too, although it does not apply to their patients. "Limited Use Codes", from the same file, is only used in Ontario.

The second point is about the same file. If it cannot be read, for example a newer file that a clinic put in its place, only the server's log says so. The card then shows no codes and no price, and that looks like a drug without any limits.

## Steps to reproduce
1. In an Ontario clinic choose `CELEBREX 200MG` on the Rx page of a synthetic test patient. The card shows "Limited Use Codes" and "$49.80/30".
2. (Read in the code, not run.) Do the same with `billregion` set to another province: the codes are gone, the price stays.
3. (Read in the code, not run.) Let `odb_formulary_file` point to a damaged file and restart: no codes, no price and no message.

## Expected
The price names the programme it comes from, and appears only where this programme applies. When the file cannot be read, the card says that prices and codes are not available.

## Actual
As described in the steps.

## Cause
Only the codes are limited to Ontario:
https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/prescribe.jsp#L635-L637

The price is asked for every drug with a DIN of eight digits, and only the amount is printed:
https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/SearchDrug3.jsp#L3374-L3382
https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/DrugPrice.jsp#L56-L71

When the file cannot be read, both lookups write to the log and answer as if the drug were not in the file:
https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/prescript/util/LimitedUseLookup.java#L160-L163
https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/prescript/util/DrugPriceLookup.java#L220-L222

The page already has the messages "Limited-use codes could not be loaded." and "The drug price could not be loaded.", but shows them only when the request itself fails:
https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/SearchDrug3.jsp#L3357-L3372

## Acceptance criteria
- [ ] The price names its programme, and does not appear in a clinic of another province.
- [ ] When the file cannot be read, the card shows the two messages that exist already.
- [ ] Unchanged: an Ontario clinic sees the same amounts and codes, and a drug that is not in the file shows neither a price nor a message.
- [ ] Unchanged: when a reload of the prices fails, the last known prices stay in use; `DrugPriceLookupUnitTest` expects this.
- [ ] `LimitedUseLookupUnitTest` and `DrugPriceLookupUnitTest` check that a file that cannot be read is reported to the page. `scripts/gap-encounter-rx-quantity-price-playwright-checks.js` reads the name of the programme.

## Context
- Checked on: `release/2026.08` at `32c5f4f151`, installed for Ontario from its Debian packages on Ubuntu 26.04 with synthetic data: the price without a label was seen. Another province and a damaged file were read in the code, not run.
- Also on `develop` at `01eeb01d95`: yes, read in the code. The page lines are the same. Both lookups were changed there, but a file that cannot be read still only reaches the log.
- Related: #6913 (its item about `LimitedUseLookup` is about loading by several users at once).
- The planned separate prescribing module (CARLOS Rx) must not copy this: price and coverage name their programme, appear only where it applies, and say so when their data could not be loaded.
