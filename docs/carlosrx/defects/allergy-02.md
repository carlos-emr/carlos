# Allergies: "SULFONAMIDES" picked from the search under "ATC Class" never warns for co-trimoxazole

> **Draft, not filed.** Priority: critical. For: `carlos-emr/carlos`. Group: [repair 1](README.md#repair-1). Text checked by a second reader.

## What happens
A person searches "sulfonam" on the allergy page and picks SULFONAMIDES from the first group, "ATC Class". The allergy is saved and looks right, but it gives no warning for sulfamethoxazole with trimethoprim, the usual "sulfa" antibiotic. In the drug data this entry stands only for a small group of vaginal creams whose two products were cancelled in 1999 and 2000, so it cannot warn for a drug that is still sold. In the allergy list it reads exactly like the entry of the "Sulfa" button, which does warn, so nobody can see which of the two a patient has.

## Steps to reproduce
1. Open the allergy page of a FAKE patient. Leave the boxes as they open (only "Drug Classes") and search "sulfonam". SULFONAMIDES is offered once under "ATC Class" and twice under "AHFS Class".
2. Pick the one under "ATC Class", choose severity Severe and save.
3. Open Rx for this patient and add TEVA-TRIMEL DS 160MG/800MG (DIN 00510645). The card shows no allergy line.
4. Controls, each on its own: a SULFONAMIDES entry under "AHFS Class", and the "Sulfa" button. Both give the red line on the same card.

## Expected
Every way of recording a sulfonamide allergy warns for co-trimoxazole, or the card says "Not checked". A person can see what an entry of the search covers before choosing it.

## Actual
Nothing on the card, which means "compared, no match" everywhere else. The entry of the search and the one of the Sulfa button both read "SULFONAMIDES" and "ATC Class" in the allergy list.

## Cause
The ATC system uses the same words for groups in different places. The drug data has the plain name SULFONAMIDES only for G01AE (gynaecological); the antibiotics are in J01E. The search result passes on an id, a type and the text, but not the class code:
https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/ChooseAllergy2.jsp#L323

so the allergy is stored without a code:
https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/prescript/pageUtil/RxAddAllergy2Action.java#L208-L215

When a drug is prescribed, the drug service turns the text back into a code, finds only G01AE, and answers "checked, no match":
https://github.com/carlos-emr/drugref2026/blob/a8d500ad3166153a499d2b42995681566e93aaa5/src/main/java/io/github/carlos_emr/drugref2026/ca/dpd/TablesDao.java#L2134-L2162

The Sulfa button stores J01E with the same text, and CARLOS compares that code itself. An allergy with the same type and text but without the code is not recognised as the same one:
https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/prescript/data/AllergyAtcClass.java#L184-L199

## Acceptance criteria
- [ ] SULFONAMIDES picked under "ATC Class" gives the same warnings as the Sulfa button.
- [ ] Allergies already recorded this way (ATC Class, SULFONAMIDES, no code) warn too, without rewriting the stored record.
- [ ] A class picked from the search is stored with its ATC code, and the search shows for each class what it covers, so that two entries with one name can be told apart.
- [ ] Unchanged: the Sulfa button and the AHFS entries, the trimethoprim warning kept on purpose (#4680), and no warning for hydrochlorothiazide, celecoxib and acetazolamide (`docs/rx-allergy-shortcuts.md`).
- [ ] `AllergyAtcClassUnitTest` and `RxShortcutIngredientAllergyUnitTest` cover the allergy without a code, and `scripts/allergy-class-shortcut-alert-playwright-checks.js` picks SULFONAMIDES from the search under "ATC Class" and sees the red line for co-trimoxazole.

## Context
- Checked on: `release/2026.08` at `32c5f4f151`, installed from its Debian packages on Ubuntu 26.04 with synthetic data.
- Also on `develop` at `01eeb01d95`: yes, `AllergyAtcClass.java` has the same lines, and the search result still passes no code.
- Related: #4576 and #4680 (the class codes of the two buttons; the entry of the search is not part of them), #6915 (umbrella for prescriptions).
- The planned separate prescribing module (CARLOS Rx) must not copy this: it stores a class with its code, shows what the class covers when it is picked, and treats entries that mean the same allergy as one.
