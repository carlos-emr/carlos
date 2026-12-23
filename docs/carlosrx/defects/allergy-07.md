# Rx: the allergy list beside the medications cuts names, so two different allergies can look the same

> **Draft, not filed.** Priority: medium. For: `carlos-emr/carlos`. Group: [repair 1](README.md#repair-1). Text checked by a second reader.

## What happens
On the Rx page the patient's allergies stand in a narrow list on the left, and a name with more than 13 letters is cut to eight letters and three dots. CHLORPROPAMIDE (recorded with anaphylaxis) and CHLORPROMAZINE (recorded with a mild rash) both read "CHLORPRO...", and "No Known Drug Allergies" reads "No Known...". The list does not say which allergy is severe, and it starts with the mild ones. The reaction appears only when the mouse rests on a name. When nothing is recorded there is only the heading "Active Allergies +", so nobody can tell "never asked" from "asked, none".

## Steps to reproduce
1. For a FAKE patient record with "Custom Allergy" CHLORPROPAMIDE (Severe, "FAKE anaphylaxis"), CHLORPROMAZINE (Mild, "FAKE mild rash") and CODEINE (Moderate).
2. Open Rx. The list reads "CHLORPRO...", "CODEINE", "CHLORPRO..."; the first one is the mild rash.
3. Press "NKDA" for a second FAKE patient and save: the list reads "No Known...".
4. Open Rx for a FAKE patient without any entry: only the heading.

## Expected
Full names, the severity beside each name, severe ones first, and a line such as "None recorded" when nobody has entered anything. The heading stands out when there are allergies.

## Actual
As above. The heading is the same plain text with and without allergies.

## Cause
Name, tooltip and the missing line for an empty list:
https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/SideLinksEditFavorites2.jsp#L91-L106
https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/commn/model/Allergy.java#L358-L364

The order is by the severity code, lowest first (1 Mild, 2 Moderate, 3 Severe, 4 Unknown, 5 No Reaction):
https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/commn/dao/AllergyDaoImpl.java#L89-L99

The heading gets a class that ends in "Red" when there are allergies, but the rule that makes it red and bold is in a style sheet this page does not load. The one it loads has no colour for it:
https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/rx/styles.css#L390-L397
https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/css/searchDrug3.css#L501-L507

## Acceptance criteria
- [ ] Every name is shown in full; it may wrap onto a second line.
- [ ] Each entry shows its severity in words, and its reaction can be read without a mouse.
- [ ] The order is Severe, Moderate, Mild, Unknown, No Reaction.
- [ ] Nothing recorded, "No Known Drug Allergies" and one or more allergies are three states that read differently.
- [ ] The heading stands out when an allergy is recorded.
- [ ] Unchanged: names and reactions stay encoded (`RxPatientLinkJspRegressionUnitTest` looks for the present expression and has to be adapted), and the list is shown only with the right to see allergies.
- [ ] `scripts/allergy-list-views-playwright-checks.js` opens Rx for the same patient and checks two long names with the same first eight letters, the order, and the empty list.

## Context
- Checked on: `release/2026.08` at `32c5f4f151`, installed from its Debian packages on Ubuntu 26.04 with synthetic data.
- Also on `develop` at `01eeb01d95`: yes, the list is the same there (one line lower), and so are the order and the style sheets.
- Related: #6915 (umbrella for prescriptions; does not mention this list), #7336 (missing data must not look like "none known").
- The planned separate prescribing module (CARLOS Rx) must not copy this: it shows allergies in full with severity and reaction, severe ones first, and has its own text for "none recorded" and for "no known drug allergies".
