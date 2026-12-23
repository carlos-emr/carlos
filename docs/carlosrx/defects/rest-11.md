# Rx: Many texts stay English in every other language, among them the allergy and interaction warnings

> **Draft, not filed.** Priority: low. For: `carlos-emr/carlos`. Group: no repair of its own: any time, or together with a change nearby. Text checked by a second reader.

## What happens
CARLOS EMR can be used in French, Spanish, Polish and Portuguese, and most of the prescription card is translated. Other parts of Rx are not: the warnings about allergies and interactions, the favourites editor, the copy page, and much of the allergies, indication and pharmacy pages. A French-speaking prescriber reads "Interactions not checked" in the middle of a French card. The heading of the favourites list is a wrong French word: "Préférence" (preference) instead of "Favoris".

## Steps to reproduce
1. Set the language of the browser to French (Canada) and open Rx for a FAKE patient.
2. Look at the heading of the favourites list on the left, and at the headings of the medication list.
3. Type "FAKE cream" in the drug search box, press "Rx personnalisé" (custom drug), confirm, and give a name. Read the line under the directions.
4. Open the favourites editor ("modifier" beside "Préférence"), the copy page ("copier"), the allergies, an indication and the pharmacy list.

## Expected
Texts of CARLOS EMR follow the language of the person. Data (names, directions, drug names) stays as it is.

## Actual
- Custom drug: the card is French, the line reads "Interactions not checked", and its explanation is English too.
- Medication list: "Entered Date", "Days to Exp" and "LT Med".
- Compared with an English browser, nearly all texts of the favourites editor, the copy page and the allergies page are the same, and most of those of the indication and pharmacy pages.
- The language files already hold 18 translated texts for the favourites editor. The editor does not use them.

## Cause
Texts are written into the pages and scripts instead of the language files. One example for each; the pages hold more:
- Allergy warnings: [allergy-alerts.js 16-34](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/share/javascript/allergy-alerts.js#L16-L34)
- Interaction warnings: [rx-interaction-warnings.js 23-34](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/share/javascript/rx-interaction-warnings.js#L23-L34)
- Main page: [SearchDrug3.jsp 2050](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/SearchDrug3.jsp#L2050), [2071](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/SearchDrug3.jsp#L2071), [2599](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/SearchDrug3.jsp#L2599)
- Medication list: [ListDrugs.jsp 212-215](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/ListDrugs.jsp#L212-L215)
- Favourites editor: [EditFavorites2.jsp 306](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/EditFavorites2.jsp#L306), [408-430](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/EditFavorites2.jsp#L408-L430). The unused translations: [oscarResources_en.properties 10802-10819](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/resources/oscarResources_en.properties#L10802-L10819)
- Copy page: [CopyFavorites2.jsp 127-130](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/CopyFavorites2.jsp#L127-L130)
- Allergies: [ShowAllergies2.jsp 636-647](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/ShowAllergies2.jsp#L636-L647), [791](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/ShowAllergies2.jsp#L791)
- Indication: [SelectReason.jsp 261-279](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/SelectReason.jsp#L261-L279)
- Pharmacies: [SelectPharmacy2.jsp 570-577](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/SelectPharmacy2.jsp#L570-L577), [597](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/SelectPharmacy2.jsp#L597)
- Print window (paper sizes): [ViewScript2.jsp 159-161](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/ViewScript2.jsp#L159-L161)
- Wrong French words: [oscarResources_fr.properties 262-265](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/resources/oscarResources_fr.properties#L262-L265)

## Acceptance criteria
- [ ] The allergy and interaction warnings come from the language files in all five languages. They are done first.
- [ ] The pages listed above have no text outside the language files, except data.
- [ ] The heading of the favourites list reads "Favoris" in French.
- [ ] An English browser shows the same texts as today.
- [ ] `TargetClinicalJspI18nTest` fails when one of these pages holds a fixed English label. Today it reads the Rx pages, but does not look for such labels there. A browser check opens the card, the favourites editor and the allergies in French and finds none of the English texts.

## Context
- Checked on: `release/2026.08` at `32c5f4f151`, installed from its Debian packages on Ubuntu 26.04 with synthetic data. Spanish, Polish and Portuguese were read in the code, not run.
- Also on `develop` at `01eeb01d95`: yes, the same texts (some lines have moved).
- Related: #1566 (open list of translation work; it names no Rx page), #7040 (messages in scripts, without these two files), #1565 (closed; it was to translate the prescription pages). The ticket [card-18](card-18.md) ("In French the card calls the duration 'length of the refill', and 'more' and 'less' change places") covers wrong words on the card itself. The ticket [list-27](list-27.md) ("Small faults in the medication list and the windows it opens") covers the reason for a stopped drug, which is shown as a code in every language.
- The planned separate prescribing module (CARLOS Rx) must not copy this: no text is written in a page or script, every key exists in all languages, and the build fails when one is missing.
