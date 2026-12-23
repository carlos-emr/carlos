# Rx: a generic name in the drug Search window opens the older editor, which does not check interactions

> **Draft, not filed.** Priority: high. For: `carlos-emr/carlos`. Group: [repair 3](README.md#repair-3). Text checked by a second reader.

## What happens
The "Search" button of the Rx page opens a window with a list of generic names on the left and brand names on the right. A brand name goes back to the Rx page as a new card, which is checked for interactions. A generic name does not: it leads to a second list, and from there to an older full-page prescription editor. That editor shows allergy warnings and the kidney panel, but it never asks for drug interactions, and nothing on it says so. A prescriber who writes the prescription there gets no warning for a drug that does warn on the Rx page.

## Steps to reproduce
1. On a synthetic test patient's Rx page, prescribe and save `TARO-WARFARIN 5MG`, so that the patient has a current medication that interacts.
2. Type `ibuprofen` in the search box and press "Search". The Search window opens.
3. Under "Generic Name" click `IBUPROFEN 15%`. (The list names the whole group of ibuprofen products this way.) A list with 84 brand names opens.
4. Click `ADVIL ARTHRITIS PAIN 400MG` and read the page that opens.
5. For comparison, open the Rx page again, press "Reset", and choose the same product with the search box.

## Expected
A product chosen in the Search window always becomes a card on the Rx page. As long as the older editor can be reached at all, it shows the same interaction warnings, or says that interactions were not checked.

## Actual
- Step 4: the page "Step 3 Write the Prescription" opens. It has no word about interactions, and the place meant for them is empty.
- Step 5: the card shows "Moderate interaction: WARFARIN".

## Cause
The Rx page opens the window with `rx2=true`. The link of a generic name leaves this out:
https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/ChooseDrug.jsp#L306

Without it, a brand name on the next page is a button that posts to the older editor and not a link that hands the product back:
https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/ChooseDrug.jsp#L329-L343
https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/ChooseDrug.jsp#L368-L381

The links in the box of drug classes below leave it out too. They open an empty list today, because of a fault in the drug service (carlos-emr/drugref2026#39), but would lead to the older editor once that is repaired:
https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/ChooseDrug.jsp#L404

In the older editor the element for interactions is there, but the only call that would fill it is commented out:
https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/WriteScript.jsp#L1851-L1852
https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/WriteScript.jsp#L2040-L2047

## Acceptance criteria
- [ ] In a Search window opened from the Rx page, every generic name, class name, brand name and further search ends in a card on the Rx page, never in the older editor.
- [ ] As long as the older editor can be reached in another way (#6915 lists "Search Drug" links that lead there), it shows the interaction warnings of the Rx page or says that interactions were not checked.
- [ ] Unchanged: choosing a brand name in the first list, and the allergy warnings of the older editor.
- [ ] `scripts/popup-opener-rx-drug-search-playwright-checks.js`, which only follows a brand name today, also follows a generic name and then a brand name, and finds the card on the Rx page.

## Context
- Checked on: `release/2026.08` at `32c5f4f151`, installed from its Debian packages on Ubuntu 26.04 with synthetic data.
- Also on `develop` at `01eeb01d95`: yes, read in the code. In `ChooseDrug.jsp` these places are one line lower; in `WriteScript.jsp` they are at 1890-1891 and 2079-2086.
- Related: #4506 and #4707 (brought the interaction warnings back on the Rx page only), #7034 (lists the interaction panel this editor would call as a route to retire or restore), #6915.
- The planned separate prescribing module (CARLOS Rx) must not copy this: it has one place to write a prescription, and every way to it runs the same checks.
