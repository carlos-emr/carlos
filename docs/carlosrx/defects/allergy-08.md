# Allergies: the search says "no results" although it searched only one group, nothing at all, or failed

> **Draft, not filed.** Priority: medium. For: `carlos-emr/carlos`. Group: [repair 1](README.md#repair-1). Text checked by a second reader.

## What happens
A person who wants to record an allergy to aspirin types "aspirin", presses Search and reads "Search returned no results. Revise your search and try again." The drug data holds 29 brand entries with this word, but the page searched only one of four groups, "Drug Classes", because only that box is ticked when it opens. The same sentence appears when no box is ticked and nothing was searched, and when the drug service does not answer. A person may then think that the drug is not in the data and type a free-text allergy, which can be compared later only if the text is exactly a name in the drug data.

## Steps to reproduce
1. Open the allergy page of a FAKE patient, leave the boxes as they are, search "aspirin", then "tylenol": the sentence above. Tick "Brand Names" and search again: both are found.
2. Untick all boxes and search "amoxicillin": the same sentence, although nothing was searched.
3. Tick only "Generic Names" and search "amoxicillin". Eight entries are found, but the page shows only the two headings "Generic Name" and "Compound" with a small plus sign. The entries are hidden until it is pressed.

## Expected
The page says what it searched and offers the other groups, asks for a group when none is ticked, says when the search could not be done, and shows the entries it found.

## Actual
One sentence for four different situations: nothing found, only one group searched, nothing searched, search failed.

## Cause
Only one box is ticked when the page opens:
https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/ShowAllergies2.jsp#L217-L221

Without a tick, the action sends an empty list of groups. The drug service cannot search with that, only prints the error, and answers "None found":
https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/prescript/pageUtil/RxSearchAllergy2Action.java#L116-L142
https://github.com/carlos-emr/drugref2026/blob/a8d500ad3166153a499d2b42995681566e93aaa5/src/main/java/io/github/carlos_emr/drugref2026/ca/dpd/TablesDao.java#L1595-L1629

When the service cannot be reached, the call swallows the error and returns null, which the action treats as an empty result:
https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/prescript/util/RxDrugRef.java#L788-L803

The sentence, and the two groups that start closed:
https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/ChooseAllergy2.jsp#L285-L288
https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/ChooseAllergy2.jsp#L312-L321

## Acceptance criteria
- [ ] A search for "aspirin" on the page as it opens leads to the entries of the drug data: either all groups are searched, or the answer names the group searched and offers the others with one click.
- [ ] With no box ticked nothing is sent, and the page asks for at least one group.
- [ ] When the drug service fails or does not answer, the page says that the search could not be done, keeps the typed word, and never says "no results".
- [ ] A group that holds entries is open.
- [ ] Unchanged: a word that exists in no group still gives "no results", and "Custom Allergy" stays available.
- [ ] `scripts/allergy-search-drug-class-playwright-checks.js` covers the first two cases. A new unit test for `RxSearchAllergy2Action` covers the failing service.

## Context
- Checked on: `release/2026.08` at `32c5f4f151`, installed from its Debian packages on Ubuntu 26.04 with synthetic data. The case "service does not answer" was read in the code, not run.
- Also on `develop` at `01eeb01d95`: yes, the same lines (in `ChooseAllergy2.jsp` one line lower).
- Related: carlos-emr/drugref2026#32 (failures in the drug service turned into empty answers in general), #6915 (umbrella; its MED1-D05-06 covers the search box that takes only 16 letters).
- The planned separate prescribing module (CARLOS Rx) must not copy this: it searches all groups at once and has separate messages for "nothing found", "nothing searched" and "search not possible".
