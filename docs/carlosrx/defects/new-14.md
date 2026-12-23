# Rx: No kidney dosing guidance appears for combination products that contain metformin or spironolactone

> **Draft, not filed.** Priority: high. For: `carlos-emr/carlos`. Group: needs a pharmacist first. Text not yet checked by a second reader.

## What happens
For metformin and seven other drugs the prescribing card shows how to lower the dose when the kidneys work less well, or that the drug should be avoided. For a combination product with the same drug, for example `JANUMET 50/500` (sitagliptin and metformin), nothing appears and nothing says that something is missing. In the installed drug data 31 of the 63 metformin products on sale and 2 of the 8 spironolactone products are concerned. A prescriber who knows the guidance from plain metformin can take the empty card for "no change needed".

## Steps to reproduce
1. Take a FAKE patient with a weight and a creatinine result.
2. Prescribe `METFORMIN 500MG`. The panel "Dosing Information" appears on the card.
3. Prescribe `JANUMET 50/500`.

## Expected
The guidance for metformin appears for every product that contains metformin, with the name of the ingredient that it is about.

## Actual
Read in the code and counted in the installed drug data: step 3 shows no panel and no message. Without guidance are all products of SEGLUROMET, JANUMET, KOMBOGLYZE, JENTADUETO, KAZANO, XIGDUO, INVOKAMET and SYNJARDY (31), and TEVA-SPIRONOLACTONE/HCTZ (2).

## Cause
The guidance is looked up with the exact class code of the product. The table has `A10BA02` for metformin and `C03DA01` for spironolactone. A combination has a code of its own, for example `A10BD07`:
https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/prescript/util/RenalDosingFactory.java#L62-L65
https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/resources/oscar/oscarRx/RenalDosing.xml#L9-L37

The card then stays empty:
https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/RenalDosing.jsp#L74-L81
https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/SearchDrug3.jsp#L3334-L3338

## Acceptance criteria
- [ ] Every product on sale that contains metformin or spironolactone shows the guidance for this ingredient. The text names the ingredient.
- [ ] A pharmacist or prescriber has decided what the text says for a fixed combination. "Give 50% of dose" cannot be followed with a tablet that holds two drugs.
- [ ] The other drugs of the table are checked for combinations in the same way.
- [ ] Unchanged: plain products show the same text as today. Eye and ear drops with ciprofloxacin still show none. A drug without guidance gets no empty box (#5752).
- [ ] `RenalDosingFactoryUnitTest` covers a combination product of each kind and the drops. `scripts/rx-interactions-renal-luc-playwright-checks.js` also adds a combination product.

## Context
- Read in the code of `release/2026.08` at `32c5f4f151`; the products were counted in the drug data that its Debian packages install (data of May 2020, products marked as sold). The card was not opened.
- Also on `develop` at `01eeb01d95`: yes, the same table and the same lookup.
- Related: #7403 (guidance for six more drugs, with the same exact lookup), #7350 (dates of creatinine results).
- The planned separate prescribing module (CARLOS Rx) must not copy this: guidance is found by ingredient, and the page says in words when it has none for a drug.
