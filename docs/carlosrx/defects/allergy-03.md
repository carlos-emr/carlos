# Allergies: updating the drug data silently removes warnings for recorded AHFS drug classes

> **Draft, not filed.** Priority: high. For: `carlos-emr/drugref2026`. Group: [repair 1](README.md#repair-1). Text checked by a second reader.

## What happens
An allergy can be recorded for a whole drug class of the group "AHFS Class", for example OPIATE AGONISTS. With the drug data shipped with CARLOS (May 2020) it warns for the drugs of that class. The files of Health Canada have not contained these classes since July 2022 (a comment in the importer says so), and the next run of Administration > Update Drugref removes them from all current products. After that the recorded allergy no longer warns for many drugs. The card shows nothing, as if the drug had been compared and was safe, and nobody is told. The search also stops offering these classes.

## Steps to reproduce
1. On a disposable installation record OPIATE AGONISTS ("AHFS Class") for a FAKE patient. Open Rx and add ZYTRAM XL 100MG (tramadol). The red line "Allergy: OPIATE AGONISTS ..." appears. (Seen.)
2. Run Administration > Update Drugref. (Not run, see "Actual".)
3. Add the same product again.

## Expected
The entry still warns. Where a class can no longer be compared, the answer is "missing", which CARLOS shows as "Not checked".

## Actual
The update itself was not run. Its effect was calculated on the shipped data: current products lose the class, cancelled ones keep it. Today 2,036 pairs of a class and the ATC code of a product that is not cancelled give a warning. Afterwards 1,134 of them would still warn, 738 would show nothing and 164 would say "Not checked". Examples:
- OPIATE AGONISTS would show nothing for tramadol, methadone, buprenorphine and oxycodone with naloxone.
- MACROLIDES would say "Not checked" for all macrolides, azithromycin and clarithromycin included.

## Cause
The current files have four columns, without a class. The importer fills the class only from the older layout with seven columns, which today is only the 2018 file of cancelled products:
https://github.com/carlos-emr/drugref2026/blob/a8d500ad3166153a499d2b42995681566e93aaa5/src/main/java/io/github/carlos_emr/drugref2026/ca/dpd/fetch/RecordParser.java#L497-L524
https://github.com/carlos-emr/drugref2026/blob/a8d500ad3166153a499d2b42995681566e93aaa5/src/main/java/io/github/carlos_emr/drugref2026/ca/dpd/fetch/DpdDownloader.java#L57-L62

A later step should fill in the classes "for allergy cross-checking" from a table `utility`. The project creates that table empty and never fills it, and it has no rows in the shipped data:
https://github.com/carlos-emr/drugref2026/blob/a8d500ad3166153a499d2b42995681566e93aaa5/src/main/java/io/github/carlos_emr/drugref2026/ca/dpd/fetch/DPDImport.java#L210-L212
https://github.com/carlos-emr/drugref2026/blob/a8d500ad3166153a499d2b42995681566e93aaa5/src/main/java/io/github/carlos_emr/drugref2026/ca/dpd/fetch/DPDImport.java#L356-L367

The check then gives the unsafe answer. The class name is still known from the cancelled products, so the check does not say "missing". It looks for the prescribed code under that class, finds no row, and returns "checked, no match". It never asks whether the prescribed drug has a class at all:
https://github.com/carlos-emr/drugref2026/blob/a8d500ad3166153a499d2b42995681566e93aaa5/src/main/java/io/github/carlos_emr/drugref2026/ca/dpd/TablesDao.java#L2164-L2192

The comment above the method promises the opposite ("not checked", the safe direction) for data without classes:
https://github.com/carlos-emr/drugref2026/blob/a8d500ad3166153a499d2b42995681566e93aaa5/src/main/java/io/github/carlos_emr/drugref2026/ca/dpd/TablesDao.java#L1885-L1892

## Acceptance criteria
- [ ] An AHFS Class allergy is answered as "missing" when no row of the prescribed ATC code carries an AHFS number.
- [ ] A class allergy that warned for a product before an update still warns for it afterwards, for example because the class numbers are carried over by ATC code from the data that is replaced.
- [ ] The search keeps offering the classes that can still be checked, and only those.
- [ ] Unchanged: a drug that has an AHFS number outside the recorded class is "checked, no match". ATC Class, Generic Name, Compound, Brand Name and typed entries answer as today.
- [ ] A new test on an in-memory database, set up like `DrugIdFromDinTest`, covers a prescribed code with a number inside the class, outside it, and without any number. This project has no test for the allergy check today.

## Context
- Checked on: `main` at `a8d500a`, the code of DrugRef 1.0.2 that CARLOS `release/2026.08` ships. Step 1 was run on an installation; the rest was read in the code and calculated with read-only queries on the shipped data. The update was not run.
- Also on `develop` of CARLOS at `01eeb01d95`: yes, it ships the same DrugRef 1.0.2.
- Related: carlos-emr/carlos#4680 (closed; describes the same loss of classes, solved in CARLOS for the Penicillin and Sulfa buttons only), #12 (closed; made failures and unknown names answer "missing"), #39 (umbrella for the importer; does not mention the classes).
- The planned separate prescribing module (CARLOS Rx) must not copy this: a class allergy counts as checked only when the prescribed drug has a class to compare, and a data update reports the recorded allergies it can no longer check.
