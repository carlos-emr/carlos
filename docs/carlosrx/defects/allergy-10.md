# Allergies: the reaction form calls the reaction "Comment" and the list puts "No Reaction" above "Severe"

> **Draft, not filed.** Priority: low. For: `carlos-emr/carlos`. Group: [repair 1](README.md#repair-1). Text checked by a second reader.

## What happens
Several small faults of the allergy page and its form lead to poor allergy records. The field for the reaction is called "Comment:", so people can take it for an optional remark, and an empty one is saved without a word. In the finished list the entry "No Reaction" stands at the top and a severe allergy comes third. Changing an entry looks like adding a second one. Each fault is small and quick to repair, so they are collected here.

## Steps to reproduce
1. Open the allergy page of a FAKE patient and press "Penicillin". The large field is called "Comment:". Leave it empty and press "Add Allergy". It is saved.
2. Record five allergies, one for each choice under "Severity Of Reaction".
3. Look at the list, then press "Modify" on one entry.

## Expected
The form asks for the reaction by its name, as the list does ("Reaction"). The most dangerous allergy comes first, and "Modify" looks like a change.

## Actual
- Order of the list: No Reaction, Unknown, Severe, Moderate, Mild.
- Column "Onset of Reaction": "Unknown 4" for an entry with an unknown onset.
- After "Modify" the form says "Adding Allergy: PENICILLINS (ATC class J01C)" and the button says "Add Allergy".
- "Severe" is small black text on dark red. Its contrast is 3.6 to 1 (calculated from the two colours); 4.5 to 1 is the usual minimum for small text.

## Cause
- Heading, label and button of the form: https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/AddReaction2.jsp#L229-L237 and
  https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/AddReaction2.jsp#L353-L355
- Only the choice under "Non Drug Indicator" is required before saving:
  https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/AddReaction2.jsp#L205-L214
- The list is sorted by the stored number, highest first, and 5 means "No Reaction", 4 "Unknown", 3 "Severe":
  https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/commn/dao/AllergyDaoImpl.java#L78-L87
- The number is added to the word for an unknown onset:
  https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/commn/model/Allergy.java#L386-L391
- The colours, and the 10 to 12 pixel text: https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/ShowAllergies2.jsp#L610-L617 and
  https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/css/allergies.css#L59-L70

The printed chart uses the same order and the same text for the onset (read in the code, not run).

## Acceptance criteria
- [ ] The field is labelled "Reaction". When it is empty, the form says so before it saves. Saving without a known reaction stays possible.
- [ ] The list runs Severe, Moderate, Mild, Unknown, No Reaction. Inactive entries stay last.
- [ ] An unknown onset reads "Unknown", without a number, on the page and on the printed chart.
- [ ] With "Modify", heading and button say that an entry is being changed.
- [ ] "Severe" reaches a contrast of at least 4.5 to 1.
- [ ] Unchanged: an odd or missing severity still reads "Unknown", and inactive entries stay grey.
- [ ] `AllergyDaoIntegrationTest` asserts the order for all five values. `scripts/allergy-unset-severity-playwright-checks.js` or `scripts/allergy-list-views-playwright-checks.js` checks label, order and onset on the page.

## Context
- Checked on: `release/2026.08` at `32c5f4f151`, installed from its Debian packages on Ubuntu 26.04 with synthetic data.
- Also on `develop` at `01eeb01d95`: yes, the same lines in all five files.
- Related: #6915 (umbrella; it already covers the start date, the age and the 16 letters of the search box, so they are left out here).
- The planned separate prescribing module (CARLOS Rx) must not copy this: the form asks for the reaction by name, and every allergy list puts the most severe entry first.
