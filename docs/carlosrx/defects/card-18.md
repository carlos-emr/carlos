# Rx: In French the card calls the duration "length of the refill", and "more" and "less" change places

> **Draft, not filed.** Priority: low. For: `carlos-emr/carlos`. Group: no repair of its own: any time, or together with a change nearby. Text checked by a second reader.

## What happens
In a French browser three things on a prescription card are wrong. The box for the length of the treatment is labelled "Durée du renouvellement", which means the length of the refill. The link that opens the lower part of the card says "less" when the part is closed and "more" when it is open. And when directions are unclear, the question that blocks the prescription is in English. A French-speaking prescriber can enter the wrong number, and may not understand why Save is refused.

## Steps to reproduce
1. Set the language of the browser to French (Canada) and open Rx for a FAKE patient.
2. Add `METFORMIN 500MG` with "Take 1 cap PO daily x 7 days then taper as directed". Read the line below the directions.
3. Press "plus" on the card three times and watch the word on the link.
4. Look at the list with the status in the opened part.

## Expected
The box is called "Durée". The link says "plus" when the part is closed and "moins" when it is open. The question and the status words are in French.

## Actual
- The box says "Durée du renouvellement".
- The link says "plus" at first. After one press the part is open and the link says "more". After the next press the part is closed and the link says "less".
- The question reads "Write the dose, frequency and duration for every dosing step before calculating the quantity."
- The status "Nullified" has no French word. "Aborted" and "Completed" are translated as commands: "Annuler", "Compléter".

## Cause
- The label of the box uses the text of the refill duration: [prescribe.jsp 261](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/prescribe.jsp#L261), [prescribe.jsp 458](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/prescribe.jsp#L458). In English this text is only "Duration" and fits both places. In French it names the refill: [oscarResources_fr.properties 6541](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/resources/oscarResources_fr.properties#L6541).
- The script compares the link with the English word "more" and writes English words: [SearchDrug3.jsp 1823-1829](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/SearchDrug3.jsp#L1823-L1829). So it is wrong in every language except English.
- The seven questions about unclear directions are written into the code: [RxUtil.java 456-460](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/prescript/util/RxUtil.java#L456-L460), [RxUtil.java 357](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/prescript/util/RxUtil.java#L357), [RxUtil.java 417](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/prescript/util/RxUtil.java#L417), [RxUtil.java 440](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/prescript/util/RxUtil.java#L440).
- The French words for the status: [oscarResources_fr.properties 6562-6565](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/resources/oscarResources_fr.properties#L6562-L6565).

## Acceptance criteria
- [ ] The length of the treatment has its own text in all five languages. The refill duration keeps its own.
- [ ] The link depends on whether the part is open, not on its text, and both words are translated.
- [ ] The seven questions come from the language files.
- [ ] The French status words describe a state.
- [ ] Unchanged: all texts in an English browser, and what the questions block.
- [ ] `TargetClinicalJspI18nTest` covers the new keys, `RxStageNoticeI18nUnitTest` or a test beside it the questions. A browser check opens and closes the card in French.

## Context
- Checked on: `release/2026.08` at `32c5f4f151`, installed from its Debian packages on Ubuntu 26.04 with synthetic data. Other languages were read in the code, not run.
- Also on `develop` at `01eeb01d95`: yes, the same code.
- Related: the ticket [rest-11](rest-11.md) ("Many texts stay English in every other language, among them the allergy and interaction warnings") lists other pages and texts. #7327 (open pull request for the directions reader) moves the questions to another file and keeps them in English.
- The planned separate prescribing module (CARLOS Rx) must not copy this: a page never decides by a displayed text, each label has its own key, and texts made on the server are translated like the page.
