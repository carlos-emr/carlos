# Rx: small faults in the medication list and the windows it opens

> **Draft, not filed.** Priority: low. For: `carlos-emr/carlos`. Group: [repair 15](README.md#repair-15). Text checked by a second reader.

## What happens
The medication list and the windows it opens have a number of small faults. Each one alone is easy to live with. Together they make the list slow to read and easy to misread. They sit on a few pages and can be fixed in one go.

## Actual
The list
1. The chosen view is not marked. After a click on "All", the mark on "Current" goes away and no other link gets one: [`SearchDrug3.jsp:777-783`](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/SearchDrug3.jsp#L777-L783).
2. While a view loads, the list disappears without a word. A patient without drugs gets the headings of the table and nothing else: [`SearchDrug3.jsp:2349-2352`](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/SearchDrug3.jsp#L2349-L2352).
3. "Days to Exp" is 0 for a drug that ends today and for one that ended a year ago. A drug without an end date gets 0 as well: [`Drug.java:1421-1427`](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/commn/model/Drug.java#L1421-L1427), [`UtilDateUtilities.java:306-307`](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/util/UtilDateUtilities.java#L306-L307).
4. One row has two date styles, 2026/12/23 and 2026-12-23: [`ListDrugs.jsp:295-301`](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/ListDrugs.jsp#L295-L301).
5. A stopped drug shows the stored code, for example "ineffectiveTreatment", instead of the words of the list of reasons: [`SearchDrug3.jsp:2132`](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/SearchDrug3.jsp#L2132). The comment typed at the stop is on no page of Rx, only in a chart note.
6. After "Del" the whole page loads again. The list goes back to "Current" and loses its sorting: [`SearchDrug3.jsp:2022`](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/SearchDrug3.jsp#L2022).
7. The box with "Stage Medication" stays at one place of the window and lies over cells of a longer list (seen at 1440 x 900 with eight drugs). It says "You have selected 1 ReRx medications": [`searchDrug3.css:33-48`](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/css/searchDrug3.css#L33-L48), [`SearchDrug3.jsp:903-913`](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/SearchDrug3.jsp#L903-L913).
8. An imported drug that has the name of an outside prescriber but no billing number is purple, but missing in the part "External" of the long view: [`Drug.java:1289-1293`](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/commn/model/Drug.java#L1289-L1293), [`ListDrugs.jsp:276-279`](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/ListDrugs.jsp#L276-L279). A drug entered on the Rx page is not affected, because an empty number is saved as 0.

The windows

9. An indication that was just saved does not show in the list. The window only closes, and the cell keeps its "+" until the list is loaded again: [`struts-prescription.xml:174-177`](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/classes/struts-prescription.xml#L174-L177).
10. The history page (a click on the drug) shows under "Provider" the user who entered the drug, also when "Prescribed by outside provider" was filled in: [`StaticScriptBean.java:118-124`](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/rx/StaticScriptBean.java#L118-L124).
11. The window with the details of a drug has the label "Non Authorative". When a unit name is stored, it has two lines called "Strength": [`DisplayRxRecord.jsp:486`](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/DisplayRxRecord.jsp#L486), [`DisplayRxRecord.jsp:362-372`](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/DisplayRxRecord.jsp#L362-L372).
12. The timeline page is 1000 pixels wide and its window 920. "Close" is cut off, and "Print" beside it is out of sight: [`SearchDrug3.jsp:1039`](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/SearchDrug3.jsp#L1039), [`MeasurementGraphAction22Action.java:125-126`](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/encounter/oscarMeasurements/pageUtil/MeasurementGraphAction22Action.java#L125-L126).

Settings and data (read in the code, not run)

13. `rx.delete_drug.hide` and `rx.profile_legend.hide` work but are not listed in `carlos.properties`. The second one hides the two long views, not the legend: [`ListDrugs.jsp:219`](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/ListDrugs.jsp#L219), [`SearchDrug3.jsp:1145`](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/SearchDrug3.jsp#L1145).
14. Rx stops with an error page when the clinic's data has two issues with the code `OMeds`, or none with the code `MedHistory`. The supplied data has one of each and the Issue Editor refuses a second one, so this can only come from older data.

## Cause
Each item has its own small cause. The place in the code stands behind the item above.

## Acceptance criteria
- [ ] 1 and 2: the chosen view is marked, also for screen readers. "Loading" and "No medications" are shown as text.
- [ ] 3: the column says "ends today", "ended" with the date, or "no end date".
- [ ] 4: one date style in the list.
- [ ] 5: the reason is shown in words, and the comment can be read in the list or on the history page.
- [ ] 6: view, sorting and place in the list stay after "Del", "Discon" and a renewal.
- [ ] 7: the box covers no drug and speaks correctly of one drug.
- [ ] 8 and 10: the name alone makes a drug external, and the history page shows the outside prescriber.
- [ ] 9: the new indication is in the list when the window closes.
- [ ] 11 and 12: correct labels, and the whole picture and both buttons are visible.
- [ ] 13 and 14: both settings are described. Two issues with one code list the notes of both; a missing issue leaves the section empty.
- [ ] Which drugs each view lists stays as it is, apart from item 8.
- [ ] `scripts/rx-profile-legend-playwright-checks.js` covers 1, 2 and 6, `scripts/rx-indication-actions-playwright-checks.js` covers 9, and a unit test of `Drug` covers 3.

## Context
- Checked on: `release/2026.08` at `32c5f4f151`, installed from its Debian packages on Ubuntu 26.04 with synthetic data. Items 8, 13 and 14, the missing end date in 3 and the second line "Strength" were read in the code.
- Also on `develop` at `01eeb01d95`: yes, the same code, some of it at shifted lines.
- Related: #6915 (`MED1-D05-01` and `MED1-D05-02`: shifted column headings and other faults of this list), #6668 (rework of the list for speed). The ticket [rest-11](rest-11.md) ("Many texts stay English in every other language") covers the fixed English labels of this list.
- The planned separate prescribing module (CARLOS Rx) must not copy this: states, reasons and dates are shown in words, in one style, and a change in a window shows at once in the list.
