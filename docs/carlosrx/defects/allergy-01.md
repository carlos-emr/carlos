# Allergies: no warning when a combination product shares an ingredient with a recorded allergy

> **Draft, not filed.** Priority: critical. For: `carlos-emr/carlos`. Group: [repair 1](README.md#repair-1). Text checked by a second reader.

## What happens
A patient is recorded as severely allergic to amoxicillin. The prescriber adds Clavulin, which contains amoxicillin. The card shows no allergy line, although its own "Ingredient" line names amoxicillin. It is the same the other way round: a recorded allergy to the brand Clavulin gives no warning for plain amoxicillin. The card also stays empty when an allergy was compared and did not match, so nothing tells the prescriber that this comparison was never made.

## Steps to reproduce
1. Open the allergy page of a FAKE patient. Search "amoxicillin" with the boxes as they open, pick AMOXICILLIN under "ATC Class", choose severity Severe, write a reaction and save. (Typing AMOXICILLIN and pressing "Custom Allergy" gives the same result.)
2. Open Rx for this patient and add CLAVULIN 500 F TAB (DIN 01916858), then HP-PAC 30MG/500MG/500MG (DIN 02238525). Neither card shows an allergy line.
3. Control: add AMOXICILLIN 500MG CAPSULE. The red line "Allergy: AMOXICILLIN Reaction: ..." appears.
4. The other way round: for a second FAKE patient tick "Brand Names", record CLAVULIN 500 F TAB, then add AMOXICILLIN 500MG CAPSULE. No allergy line. Control: CLAVULIN 875 does warn.

## Expected
A warning whenever the prescribed product contains the recorded drug, or one of the ingredients of the recorded product. "Not checked" when that comparison could not be made. An empty line only when it was made and nothing matched.

## Actual
| Recorded allergy (how it was picked) | Prescribed | The card shows |
| --- | --- | --- |
| AMOXICILLIN (ATC Class, or typed) | CLAVULIN 500 F TAB, HP-PAC | nothing |
| AMOXICILLIN (AMOXICILLIN TRIHYDRATE) (Generic Name) | CLAVULIN 500 F TAB | nothing |
| CODEINE (ATC Class) | TEVA-LENOLTEC NO. 3 | nothing |
| CLAVULIN 500 F TAB (Brand Name) | AMOXICILLIN 500MG CAPSULE | nothing |
| PERCOCET 5MG/325MG (Brand Name) | OXYCODONE HYDROCHLORIDE 10MG TABLET | nothing |
| ADVIL COLD AND SINUS CAPLET (Brand Name) | IBUPROFEN 400MG | nothing |
| AMOXICILLIN 5MG (Ingredient) | AMOXICILLIN 500MG CAPSULE | "Not checked: AMOXICILLIN 5MG ...", the same line as on a ramipril card |

This is not a rare case. The rule under "Cause" was applied to the shipped drug data (May 2020): every combination product that is not cancelled, against each of its own ingredients that the search offers as an ATC Class entry. Without infusion and dialysis solutions and medical gases these are 1,180 pairs from 823 products. 53 of them warn, 1,127 show nothing.

Until this is corrected, the "Penicillin" button does warn for Clavulin and HP-PAC, and OPIATE AGONISTS from the group "AHFS Class" for TEVA-LENOLTEC NO. 3 and PERCOCET.

## Cause
The drug service receives only the ATC code of the prescribed product, and a combination product has a code of its own: Clavulin is J01CR02, HP-PAC is A02BD07, amoxicillin is J01CA04. The service compares codes, finds no match and answers "checked, no match". Entries of the type "Ingredient" are not implemented there:
https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/prescript/data/RxDrugData.java#L942-L946
https://github.com/carlos-emr/drugref2026/blob/a8d500ad3166153a499d2b42995681566e93aaa5/src/main/java/io/github/carlos_emr/drugref2026/ca/dpd/TablesDao.java#L2134-L2162
https://github.com/carlos-emr/drugref2026/blob/a8d500ad3166153a499d2b42995681566e93aaa5/src/main/java/io/github/carlos_emr/drugref2026/ca/dpd/TablesDao.java#L2194-L2257

CARLOS already compares the exact ingredients by DIN, because a code proves nothing for a combination product (#4680). It does so only for entries made with the Penicillin and Sulfa buttons. Every other entry leaves the loop earlier, at line 963, 967 or 972:
https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/prescript/data/RxDrugData.java#L958-L995

So the correction belongs in CARLOS. A recorded brand is stored with its DIN, so its ingredients can be read in the same way:
https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/prescript/pageUtil/RxAddAllergy2Action.java#L258-L267

## Acceptance criteria
- [ ] Every pair in the table gives the red warning, and the line names the ingredient that matched.
- [ ] A recorded brand is compared by all its ingredients, not only by its own code.
- [ ] A strength or a salt in the name does not prevent the match ("AMOXICILLIN 5MG", "CODEINE PHOSPHATE" for CODEINE). Whole names only: a part of a word never matches.
- [ ] When the ingredients of the prescribed or of the recorded product cannot be read, the card says "Not checked".
- [ ] Unchanged: products with one ingredient, AHFS Class entries, and the Sulfa cases of `docs/rx-allergy-shortcuts.md` (trimethoprim warns on purpose; hydrochlorothiazide, celecoxib and acetazolamide do not warn).
- [ ] `docs/rx-allergy-shortcuts.md` describes the new rule. Today it says that the ingredient comparison of the two buttons does not infer an allergy from a brand or from a typed description.
- [ ] `RxDrugDataAtcClassAllergyUnitTest` and `RxShortcutIngredientAllergyUnitTest` cover each row of the table, and `scripts/allergy-rx-alert-playwright-checks.js` records AMOXICILLIN and adds CLAVULIN, and the reverse.

## Context
- Checked on: `release/2026.08` at `32c5f4f151`, installed from its Debian packages on Ubuntu 26.04 with synthetic data.
- Also on `develop` at `01eeb01d95`: yes, `RxDrugData.java` has the same lines, and a recorded brand is stored with its DIN there too.
- Related: #4680 (the ingredient comparison for the two buttons), #4576 (the class code of the two buttons), #6915 (umbrella for prescriptions), carlos-emr/drugref2026#39 (why an ingredient name can carry a strength such as "5MG").
- The planned separate prescribing module (CARLOS Rx) must not copy this: it compares ingredients with ingredients, for the product and for the recorded allergy, and shows an empty result only when that comparison was made.
