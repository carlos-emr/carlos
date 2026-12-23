# Charts: ChartSpace has no way to open Rx or Allergies

> **Draft, not filed.** Priority: medium. For: `carlos-emr/carlos`. Group: [repair 12](README.md#repair-12). Text checked by a second reader.

## What happens
ChartSpace, the new chart that a user can switch on as a preview, shows the patient's medications and allergies. From there a doctor cannot open Rx or Allergies. The rows are coloured like links, but a click opens nothing. The header has links to the master record, the appointment history and the calculators, and none to Rx. To prescribe or to add an allergy, the doctor has to open the legacy chart first, or go back to the schedule.

## Steps to reproduce
1. In Preferences > eChart, set "Open Charts in ChartSpace (Preview)" to "Yes".
2. Open the chart of a FAKE patient with a medication and an allergy.
3. Click a row in "Medications" and one in "Allergies". Click the two headings.
4. Look for a link to Rx on the page.

## Expected
The boxes "Medications" and "Allergies" open Rx and Allergies of this patient, as their headings in the legacy chart do.

## Actual
No page opens. None of the 48 links and buttons of the page leads to Rx or Allergies. Only "Open legacy eChart" helps.

## Cause
- The header knows three links to other patient pages: [`ChartSpaceHeaderItem.java:75-78`](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/chartspace/ChartSpaceHeaderItem.java#L75-L78), [`chartSpace.jsp:426-434`](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/chartspace/chartSpace.jsp#L426-L434). The "Links" widget can only hold eForms: [`LinksWidgetType.java:41-46`](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/chartspace/LinksWidgetType.java#L41-L46).
- The rows of both boxes have the colour of a link: [`chartspace.css:273-274`](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/css/chartspace.css#L273-L274). The rows in the legacy chart also look like links and do nothing; only the headings there open a page: [`EctDisplayRx2Action.java:135-136`](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/encounter/pageUtil/EctDisplayRx2Action.java#L135-L136).
- The project's own draft of the page planned "Add an allergy" and "Open Rx" for the two boxes: [`chartspace-mockup.js:29-30`](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/docs/chartspace/chartspace-mockup.js#L29-L30).

## Acceptance criteria
- [ ] "Medications" opens Rx and "Allergies" opens Allergies for this patient. Only users who may open these pages see the links.
- [ ] In both charts a row that looks like a link opens a page. A row that opens nothing does not look like a link.
- [ ] After a change there, the box is up to date without a page reload.
- [ ] `scripts/chartspace-playwright-checks.js` opens both pages from ChartSpace and checks the patient name, also with a login without the right for Rx.

## Context
- Checked on: `release/2026.08` at `32c5f4f151`, installed from its Debian packages on Ubuntu 26.04 with synthetic data.
- Also on `develop` at `01eeb01d95`: yes, no link to Rx there either.
- Related: #7318 (open pull request for the same page; it does not add a link to Rx or Allergies).
- The planned separate prescribing module (CARLOS Rx) must not copy this: every place that shows medications or allergies has a real link to the page where they can be changed, for users who may use it.
