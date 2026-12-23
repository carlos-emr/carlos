# Rx: A favourite made from a generic drug turns into one brand, and that brand name is printed

> **Draft, not filed.** Priority: medium. For: `carlos-emr/carlos`. Group: [repair 14](README.md#repair-14). Text checked by a second reader.

## What happens
A prescriber picks a generic from the drug search, for example `CIPROFLOXACIN 500MG TABLET`, and presses "F" to keep it as a favourite. The favourite is stored under the name of one brand, "CIPRO 500MG". The next prescription from it shows and prints that brand. Nothing says so: after "F" the open card still shows the generic name. The pharmacy then reads a brand that nobody chose, and the patient may have to pay for it.

## Steps to reproduce
1. In Rx, type "ciprofloxacin 500" for a FAKE patient and pick `CIPROFLOXACIN 500MG TABLET`.
2. Write "Take 1 tab PO BID x 7 days", press "F" (add to favourites, at the top right of the card) and give the favourite a name.
3. Press "Reset", choose the new favourite in the left column and look at the card.
4. Press "Save And Print".

## Expected
Favourite, card and paper say CIPROFLOXACIN 500MG TABLET, as picked.

## Actual
| Picked in the search | Favourite, new card and paper |
| --- | --- |
| CIPROFLOXACIN 500MG TABLET | CIPRO 500MG |
| AMOXICILLIN 500MG CAPSULE | NOVAMOXIN 500MG |
| ACYCLOVIR 5%/HYDROCORTISONE 1% CREAM | XERESE 5%/1% |

A brand such as `RAMIPRIL 10MG` keeps its name. Saving the generic without "F" stores and prints the generic name, and so does a renewal.

## Cause
- For a generic the server keeps two names. The picked name goes into one field, and the brand field gets a product that the drug service chose: [RxWriteScript2Action.java 1114-1115](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/prescript/pageUtil/RxWriteScript2Action.java#L1114-L1115), [RxWriteScript2Action.java 1175-1179](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/prescript/pageUtil/RxWriteScript2Action.java#L1175-L1179).
- The card shows the picked name: [prescribe.jsp 176-182](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/prescribe.jsp#L176-L182). A normal save sends that name back and corrects the brand field: [RxWriteScript2Action.java 1919-1929](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/prescript/pageUtil/RxWriteScript2Action.java#L1919-L1929).
- "F" copies the brand field from the server and never looks at the picked name: [RxPrescriptionData.java 2416-2417](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/prescript/data/RxPrescriptionData.java#L2416-L2417).

## Acceptance criteria
- [ ] A favourite made from a generic keeps the name that the card shows. The card made from it, the stored drug, the paper and the PDF all have that name.
- [ ] Unchanged: favourites made from a brand, from a custom drug, and from a drug in the medication list.
- [ ] It is decided what to tell clinics about favourites that already carry a brand nobody chose.
- [ ] `RxFavoriteSaveUnitTest` saves a card whose picked name differs from its brand field and asserts the stored name. `scripts/rx-favourite-card-handoff-playwright-checks.js` does "F" on a generic and reads favourite, card and preview.

## Context
- Checked on: `release/2026.08` at `32c5f4f151`, installed from its Debian packages on Ubuntu 26.04 with synthetic data. Three of three generics changed.
- Also on `develop` at `01eeb01d95`: yes, the same code.
- Related: #6915 (other faults of the prescription draft; this one is not in its list). A stored generic also carries the drug number (DIN) of that one brand, with or without "F"; this ticket does not change that.
- The planned separate prescribing module (CARLOS Rx) must not copy this: the picked entry (brand or generic, with its name and codes) is stored as one unit, and a favourite copies exactly that unit.
