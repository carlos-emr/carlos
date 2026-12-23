# Interactions: records written for a drug class are not applied to its drugs, so major warnings never show

> **Draft, not filed.** Priority: critical. For: `carlos-emr/drugref2026`. Group: [repair 2](README.md#repair-2). Text checked by a second reader.

## What happens
The prescribing page asks the drug service whether the drugs on a prescription interact. The service holds 3,872 interaction records. In 1,211 of them at least one side is a drug class and not a single drug, for example "narcotic analgesics" with "MAOIs"; 49 of these are graded major. The service only compares whole codes. A product carries the code of its own substance (meperidine is `N02AB02`), not the code of its class (`N02A`), so a record written for a class is not found for the drugs in that class. The card then looks the same as a card that was checked and is clear.

For the same reason a combination product is not matched with a record written for one of its ingredients.

## Steps to reproduce
Use a synthetic test patient without current medications. Nothing has to be saved.
1. Open the patient's Rx page. Search for `nardil` and choose `NARDIL 15MG`, then search for `demerol` and choose `DEMEROL 50MG - LIQ IM IV SC 50MG/ML`. Look at both cards.
2. Press "Reset". Do the same with `AZILECT 0.5MG` (rasagiline) and `ULTRAM 50MG` (tramadol).
3. For comparison, press "Reset" and choose `TARO-WARFARIN 5MG` and `IBUPROFEN 400MG`.
4. For the combination product, choose `CARBOLITH 300MG` (lithium) with `HYDROCHLOROTHIAZIDE 25MG`, press "Reset", and choose `CARBOLITH 300MG` with `HYZAAR 100MG/12.5MG` (losartan and hydrochlorothiazide).

## Expected
Steps 1 and 2 warn on both cards: the records for `N02A` with `N06AF` and with `N04BD` are graded major and say "Major problem with meperidine; morphine appears safer". Lithium warns with the combination product as it does with plain hydrochlorothiazide.

## Actual
- Steps 1 and 2: no warning. The check answers `{"status":"checked","level":0,"warnings":[],"unchecked":[]}`.
- Step 3: "Moderate interaction" on both cards.
- Step 4: "Moderate interaction" with plain hydrochlorothiazide, nothing with the combination.

## Cause
The lookup compares both sides of a record with the exact codes it was given, and the answer carries only the record's own codes:
https://github.com/carlos-emr/drugref2026/blob/a8d500ad3166153a499d2b42995681566e93aaa5/src/main/java/io/github/carlos_emr/drugref2026/plugin/Holbrook.java#L178-L199

The prescribing page puts a warning on a card only when the card's code is exactly one side of the record. A wider match in the service alone would therefore still show nothing:
https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/prescript/util/RxInteractionWarningService.java#L254-L262

Counted on the installed drug data: 316 pairs of marketed substances fall under a major class record, and 306 of them have no record of their own. An update of the drug data loads a larger interaction table (18,562 records), but its class records stay unmatched in the same way. 31 class records do match today, because some products are filed under the short code `M02AC` itself; none of these is major.

## Acceptance criteria
- [ ] A record written for a class is found for every drug in that class, on either side of the record.
- [ ] The answer names the requested drug or drugs each record was found for, so the page can put the warning on the right cards.
- [ ] A clinician reviews the class records before they are shown. 126 of the 316 pairs are an oral contraceptive (`G03A`) with a penicillin or a tetracycline, for example amoxicillin.
- [ ] When a record for the drug itself and a class record cover the same pair, the drug's own record counts and the pair is shown once. (Salicylates with lithium: the own record says "no effect", the class record for NSAIDs warns.)
- [ ] A combination product is also checked against the records of its ingredients. This needs a way from an ingredient to its code and may become its own ticket.
- [ ] No drug warns against itself.
- [ ] Unchanged: step 3, and `MYOFLEX ARTHRITIC CREAM 15%` with `IBUPROFEN 400MG` ("Minor interaction").
- [ ] `HolbrookAvailabilityTest` gains a class record with a drug of that class and with a drug outside it, which stays silent; `RxInteractionWarningServiceUnitTest` in CARLOS checks the card it lands on.

## Context
- Checked on: CARLOS `release/2026.08` at `32c5f4f151` with drug service `1.0.2`, installed from the Debian packages on Ubuntu 26.04 with synthetic data. The counts are read-only queries on that install.
- Also on `develop` at `01eeb01d95`: yes, the CARLOS lines are the same. The drug service was read at `a8d500ad31`.
- Related: carlos-emr/drugref2026#39 (other faults of this service; class records are not among them), carlos-emr/carlos#4506 and carlos-emr/carlos#4707 (brought the warnings back on the Rx page).
- The planned separate prescribing module (CARLOS Rx) must not copy this: it compares every drug by its own code, by the class codes above it and by the codes of its ingredients.
