<!-- Copyright (c) 2026 CARLOS Contributors. All Rights Reserved. SPDX-License-Identifier: AGPL-3.0-only -->

# Evidence for the corrections from COR-06 on

The corrections are listed in [Corrections for clinical review](corrections-for-review.md).

Line numbers: original CARLOS is `d09ece3da`, OSCAR 19 is Stable 2026 build 5040, OSCAR Pro is the reference
copy used for this work. “Lines opened” means that the lines were read in the source for this page. “Replayed” means that a small copy
of the routine was run in node or Python. Where a running program, a browser or a database was used, the entry says so.

### COR-06 · INR record (`bc-inr`)

* OSCAR 19 `formbcinr.jsp` 566–576: the loop goes on by two (`i=i+2`) also after it removed two entries at position `i`; 577–597: what is left is placed in the next empty row, in pink. OSCAR Pro 568–595 and original CARLOS 578–605 are the same.
* `FrmBCINRRecord.getLastLabDate` (OSCAR 19, 73–102) gives the date of the last filled row.
* Source: The comment in the original code states the intention: “get rid of the old lab data”.
* How it was checked: Lines opened in all three. The loop was replayed in Python with three results; the one of 8 February survives.

### COR-07 · Heart failure (`chf`): eGFR, all three visits

* `if (document.forms[0].sex.value="F")` has one equals sign, so it sets F instead of asking for it: OSCAR 19 `formchf.jsp` 463, original CARLOS 464, OSCAR Pro 464. The hidden field `sex` is at OSCAR 19 490–491.
* `formchf.sex` is a stored column (OSCAR 19 `oscarinit.sql` 11252), and `FrmRecordHelp.updateResultSet` writes every posted field whose name matches a column.
* The differences register has this as D04 but names original CARLOS only. It is in all three.
* Source: NIDDK, previous eGFR equations: MDRD = 175 × (creatinine in µmol/L ÷ 88.4)^-1.154 × age^-0.203 × (0.742 if female). https://www.niddk.nih.gov/research-funding/research-programs/kidney-clinical-research-epidemiology/laboratory/glomerular-filtration-rate-equations/adults/previous (The form uses the older factor 186, see Q-02.)
* How it was checked: Lines opened in all three. The function was replayed in node.
* Same number typed again. The new forms keep a stored result as long as no input was changed, and they count an input as unchanged when it has its stored number again. A second reviewer ran this in the package: a man with a saved creatinine of 100 and a saved eGFR of 52. After 101 the form gave 69, after 100 again 52, without a word. With this correction 100 gives 70. The original calculated at every change of the box, OSCAR 19 `formchf.jsp` 986–1000.
* For all calculations that run by themselves: once somebody has changed an input in the open window, the result follows the inputs. Opening a record changes nothing, as before. Built in engine commit 83dbfc3c3f4. We ran the tests of the calculating part of the page in Node (223, all passed), among them the cases for this, and the 83 tests of `chf.test.js` with this engine, all passed. The same cases are there for the server since 20b1123ccc0, which says that they were not run yet.

### COR-147 · Birth date in the chart that is no real date

* The chart keeps year, month and day as three texts. `UtilDateUtilities.calcDate` makes a date of them without a check: OSCAR 19 and OSCAR Pro (`PMmodule/utility`) 78–86, original CARLOS 107–115. Java moves a month 00 to December of the year before, and 31 February to the first days of March. We ran this one step with the three numbers: 2020, 0, 15 gave 2019/12/15, and 2020, 2, 31 gave 2020/03/02.
* Growth charts: `FrmGrowth0_36Record.java` 28 and 51 and `FrmGrowthChartRecord.java` 26 and 51 in OSCAR 19 and OSCAR Pro; the ages are counted from this date, OSCAR 19 `formGrowth0_36.jsp` 223 and `formGrowthChart.jsp` 256. The date is read from the chart again each time, also for a saved form.
* The same call stands in other record classes, for example OSCAR 19 `FrmBCAR2012Record.java` 65, `FrmBCAR2020Record.java` 83 and 131, `FrmLabReq07Record.java` 94, `FrmLabReq10Record.java` 84 and `FrmchfRecord.java` 51.
* The sentence of the new forms: “The chart has no complete date of birth (year 2020, month 00, day 15). …”. It stands in 18 packages.
* Source: The form shows a birth date that nobody entered.
* How it was checked: Lines opened; the original programs were not run. New behaviour: package commits 1bcc736, 002cabd and 369fd15. We ran the unit tests of both growth charts (23 and 25, all passed) and the tests named “(G46)” of the BC antenatal records 2007 and 2020, and they passed. The other packages were only searched for the sentence.
* The due date of the growth chart 0–36 months: `calcAge` takes the box `edc` only when it has more than nine characters, and then reads it without a check; otherwise it counts from the birth date. OSCAR 19 `formGrowth0_36.jsp` 218–253, original CARLOS 237–238.
* New behaviour for the due date: package commit d02428c. We ran its tests, 27 of 27 passed. Two of them have “(COR-147, G38)” and compare with the function of the original page: “March 2017” gave “NaN.NaN” there, 30/03/2017 gave 985.8, and “2017”, “2017/02” and “?” gave the age from birth. No browser and no server was used.
* The Rourke records are not part of this row.
* The sentence names the parts of the date in 13 of these packages. In `chf`, `counseling`, `invoice`, `letterhead` and `mental-health` it says only that the chart has no complete date of birth, until these packages are built again. A later test looks at all forms (package commit 03b2b71, `birth-date.test.js`). We ran it: no form enters such a date.

### COR-148 · Best possible medication history: lists of two patients mixed

* `JsonUtil.java` (`form/pharmaForms/formBPMH/util`) has one list for the whole program, `private static final JSONArray jsonArray`: OSCAR 19 41, OSCAR Pro 42. `pojoCollectionToJson` empties it, fills it and turns it into text, without a lock (OSCAR 19 48–62). A second request in between empties the list of the first one or adds to it.
* `BpmhFormHandler.saveFormHistory` calls it for the medicines and again for the allergies: OSCAR 19 281 and 286, OSCAR Pro 258 and 262. This happens at “Save” and when a new list is printed, `BpmhFormRetrieve.java` 95 and 137.
* A second place, only read: `BpmhFormRetrieve.java` 56 keeps the object that does the work in a field of the action. Struts 1 has one action for all requests, so two requests at the same moment can use the object of the other one. Then a whole list can go to the wrong place.
* Original CARLOS is not concerned. It makes a new list for each call (`JsonUtil.java` 60–76), and each request has its own action (`BpmhFormRetrieve2Action.java` 75). Lists that come from OSCAR 19 are shown as they were stored.
* How to recognise it: each medicine from the chart is stored with `demographicId`, the number of its patient (OSCAR 19 `BpmhFormHandler.java` 511, `Drug.java` 393, `BpmhDrug.java` 46), and each allergy with `demographicNo`. The number of another patient is therefore a sign. A medicine that was typed by hand has an empty number. A list without the number of another patient proves nothing.
* One list in the memory serves both calls. So the medicines of one patient can also get allergies of the other one. We saw this in a second run of the class, with six medicines of one patient and six allergies of the other. How the old page shows such an entry was not tried.
* Source: The program itself: a list belongs to one patient.
* How it was checked: Lines opened in all three. We ran the class `JsonUtil` of OSCAR 19 outside of the program, with two made-up patients of eight medicines each and two threads at the same moment, 500 times. Of the 1000 lists, 921 were right. 73 had medicines of the other patient, 4 lacked some of their own, and 2 were no list at all. In all 73 the number of the other patient stood at the foreign medicines. Two saves at exactly the same moment are rare in a clinic, so these numbers say that it can happen, not how often. No server was used, and no real list was looked at.
* The query `review/medication-lists-other-patient.sql` was run on MariaDB 11.8.8, in a read-only transaction, in the tables of original CARLOS and in those of OSCAR 19, each with an empty and with a strict `sql_mode`, the last one also with `ONLY_FULL_GROUP_BY`. There were 36 made-up lists: own lists, lists that the class of OSCAR 19 had mixed, a whole list of somebody else, the numbers 12 and 123 in both directions, other numbers inside a comment, entries without a number, no list at all, 400 entries, and charts merged directly, over three steps, undone, and merged again. The texts came from the classes of OSCAR 19 and of original CARLOS or were made in their form. The result was the same as that of a second program that reads the lists as JSON: 28 rows, with the same hints, numbers and names. It names nothing for the lists that are right. In 5000 lists of 18 kB each it found the 100 that had been changed, in about a minute on a busy machine. It was not run on MySQL and not on real lists.
* New form: package commit 363770b has two tests with “(COR-148)”. Two lists that are made at the same time have each their own medicines and allergies, and an old list with an entry of another chart is shown as it is stored, with that number among its details. We ran both in Node, and they passed. Two saves at the same moment on a server are not tested yet.

### COR-173 · BC antenatal record 2020, page 2: “Referral hospital”

* The value of the box `t_plannedBirthReferralHospital` is a choice of two: when nothing is stored, the setting `BCAR_hospital`, and otherwise an empty text. The second part should be the stored answer. Original CARLOS `formBCAR2020pg2.jsp` 265–267, OSCAR 19 245. OSCAR Pro has the stored answer there (181). We searched the pages of the forms in CARLOS and OSCAR 19 for the same choice and found no second box with it.
* The word “null”: no file of CARLOS or OSCAR 19 sets `BCAR_hospital`, and a page writes a missing setting as “null”. OSCAR 19 asks with `== ""`, which is not true there, so the box is always empty. By the source that depends on the version of Java.
* Source: The program contradicts itself: the answer is in the record and on its paper, and the page does not show it. OSCAR Pro shows it.
* How it was checked: a second reviewer ran original CARLOS (d09ece3da) in a browser, BC, with a made-up patient, and typed only the box that the table names. We read the rows in the database and the paper of the last save.

| Save of page 2 | Typed | Stored as referral hospital |
| --- | --- | --- |
| 1, new record | place of birth at 20 weeks | “null” |
| 2 | referral hospital | the hospital |
| 3 | place of birth at 36 weeks | nothing |
| 4 | place of birth at 20 weeks | “null”, also on the paper |

* The other pages do not touch it: in the same database another record kept its hospital through the saves of the other pages. The published 2026.08.0-alpha1 and beta10 and `main` still ask for the setting in this box (read on GitHub, 22 December 2026).
* New behaviour: the package keeps the box like every other answer (`form.json` 598, `storage.json` 686). Read, not run. The package that we read still shows and prints an old “null”; what the row says about it is built in the package commits 8555015 and 865ec73, which are not published yet. We ran the package test for the referral hospital, without a server or a browser, and it passed: a new record, a stored hospital and a stored “null”, on the page and on paper.
* A query for clinics, for reading only. It lists each version that has a hospital when the next one of the same record has none. We ran it on the database of the comparison, and it lists save 2 of the table above. Somebody may also have emptied the box on purpose. The result names patients: handle it like a chart.

```sql
SELECT a.demographic_no, a.id AS version, d.val AS hospital, MIN(b.id) AS next_version
FROM formBCAR2020 a
JOIN formBCAR2020Data d ON d.form_id = a.id AND d.page_no = 2
  AND d.field = 't_plannedBirthReferralHospital' AND d.val NOT IN ('', 'null')
JOIN formBCAR2020 b ON b.demographic_no = a.demographic_no AND b.formCreated = a.formCreated AND b.id > a.id
GROUP BY a.demographic_no, a.id, d.val
HAVING NOT EXISTS (SELECT 1 FROM formBCAR2020Data e WHERE e.form_id = MIN(b.id) AND e.page_no = 2
  AND e.field = 't_plannedBirthReferralHospital' AND e.val NOT IN ('', 'null'));
```
* OSCAR 19 (Stable 2026 build 5040), run by the second reviewer, rows read by us: the referral hospital was typed and saved, another answer of page 2 was changed, and the record saved again. The box was empty when the record was opened, the first version has the hospital, and the next one has no row for it. The word “null” was not stored.

### COR-177 · BC antenatal records 2012 and 2003: type of an earlier birth

* 2012, box `pg1_deliType1`, `maxlength` 15: OSCAR 19 `formbcar2012pg1.jsp` 1284–1286, OSCAR Pro 1286, original CARLOS 1469–1471. The boxes of births 2 to 5 have 30 (OSCAR 19 1347, 1405, 1462 and 1520), and so has the column of all five (`oscarinit_bc.sql` 1731). The edition 2007 has 30 in all five boxes and in the columns.
* A choice from the list of the page is put into the box by a script, and then the limit of 15 does not count.
* 2003: the five boxes and their columns hold 15 (`oscarinit_bc.sql` 1029, original CARLOS `V1.0.1__bc_schema.sql` 162), and the list of the page offers “Vacuum and Forceps” and “Forceps Trial and C-section” (OSCAR 19 `formbcarpg1.jsp` 607 and 612).
* Source: The form contradicts itself: its own list has choices that its own box or column cannot take.
* How it was checked: a second reviewer ran both forms with a made-up patient, and we read the stored answers and the PDF files. 2012, typed: “Forceps Trial a” in the record and on paper, in OSCAR 19 (Stable 2026 build 5040) and in original CARLOS (d09ece3da). 2012, chosen from the list: stored whole in both. 2003, chosen from the list, original CARLOS: “Forceps Trial a”, “Vacuum and Forc” and “C-section” were stored and printed. By the report the page had the whole words until the save, and there was no message. 2003 was not run in OSCAR 19 or OSCAR Pro, and 2012 not in OSCAR Pro; the list and the columns are the same. The database cuts too long text without a word (see COR-89). One that is set to refuse it would refuse the save.
* New form: 2012 takes 30 characters (`form.json`). 2003 keeps the limit of the column; when a longer text is chosen or typed, a message says: “… is longer than the 15 characters that this record can keep here. Type a shorter form.” Read in the package, not run.
* Two queries for clinics, for reading only. They list the records with a type of exactly 15 letters. We ran the first one on the database of OSCAR 19 of the comparison, and it found the made-up record. The second was not run. The result names patients: handle it like a chart.

```sql
SELECT demographic_no, ID, formEdited, pg1_deliType1 FROM formBCAR2012 WHERE CHAR_LENGTH(pg1_deliType1) = 15;
SELECT demographic_no, ID, formEdited, pg1_deliType1, pg1_deliType2, pg1_deliType3, pg1_deliType4, pg1_deliType5 FROM formBCAR
WHERE 15 IN (CHAR_LENGTH(pg1_deliType1), CHAR_LENGTH(pg1_deliType2), CHAR_LENGTH(pg1_deliType3), CHAR_LENGTH(pg1_deliType4), CHAR_LENGTH(pg1_deliType5));
```

### COR-08 · BC antenatal record 2007 and 2012: due date from the last menstrual period

* `calByLMP` sets year, month and day one after the other on today's date: OSCAR 19 `formbcar2007pg1.jsp` 497–511 and `formbcar2012pg1.jsp` 457–471; original CARLOS 600–603 and 553–556; OSCAR Pro 506–509 and 465–468.
* Source: American College of Obstetricians and Gynecologists, Committee Opinion 700, Methods for Estimating the Due Date, May 2017, page 1: “By convention, the EDD is 280 days after the first day of the LMP.” https://www.healthcare.uiowa.edu/familymedicine/fpinfo/OB/OB2017/ACOG%20redating%20gestational%20age.pdf
* Source: The 2003 edition of the same form sets year, month and day in one step and is right (OSCAR 19 `formbcarpg1.jsp` 376).
* How it was checked: Lines opened in all three. Replayed in node for every day of 2026 with periods 5 to 30 weeks back: 132 of 9,490 combinations are wrong by more than a day, all of them on the 29th, 30th or 31st.

### COR-09 · Heart failure (`chf`): eGFR without a creatinine

* `geteGFR`: OSCAR 19 `formchf.jsp` 450–471, OSCAR Pro 463–470, original CARLOS about 452–472. `checkIt` lets an empty box through (OSCAR 19 373–385); the calculation runs on change (987 and the two sister rows).
* A single 0 is refused by the box, and a box that was never touched is not calculated. So the fault needs a cleared box or 00/000.
* Source: NIDDK, previous eGFR equations: MDRD = 175 × (creatinine in µmol/L ÷ 88.4)^-1.154 × age^-0.203 × (0.742 if female). https://www.niddk.nih.gov/research-funding/research-programs/kidney-clinical-research-epidemiology/laboratory/glomerular-filtration-rate-equations/adults/previous (The form uses the older factor 186, see Q-02.) The equation needs a measured creatinine: dividing by zero gives infinity, which the form then cuts to 90.
* How it was checked: Lines opened; replayed in node: blank, 00 and 000 all give 90.
* Saved record with an empty creatinine and an eGFR of 90: a second reviewer typed 150 (eGFR 44) and deleted it again, and the 90 came back. The decision that is described at COR-07 ends this too.

### COR-10 · Rh immune globulin (`rh-immune-globulin`): weeks of pregnancy

* `calculateGestationAge`: OSCAR 19 `UtilDateUtilities.java` 315–340, original CARLOS 359, OSCAR Pro 289. Used at `formRhImmuneGlobulin.jsp` 248 and 253 (CARLOS 266, Pro 251) and `RhInjectionDisplay.jsp` 58 (CARLOS 92, Pro 59).
* The routine steps back from the due date while the day is not after it. With a time of day it always ends one week high; with dates only it is right on exact weeks.
* Source: Eurostat glossary, Gestational age (definition of the World Health Organization): “Gestational age is expressed in completed days or completed weeks”; 280 to 286 completed days count as 40 weeks. https://ec.europa.eu/eurostat/statistics-explained/index.php?title=Glossary:Gestational_age
* Source: The form contradicts its own list of injections, which shows one week less on the same day when the injection falls on an exact week.
* How it was checked: Lines opened in all three. Port replayed: on the form 23w6d gives 24, 24w0d 25, 27w0d 28, 28w0d 29, 40w0d 41; in the list 27w0d gives 27, 27w1d 28, 28w0d 28, 28w1d 29.

### COR-160 · Rh immune globulin: weeks of an injection whose day is not known

* The chart stores the first day of the year or month and, beside it, a mark that the rest is not known. The list prints the date with this mark (“2015”), but gives the stored day to the calculation: `RhInjectionDisplay.jsp` OSCAR 19 58, OSCAR Pro 59, original CARLOS 89–92.
* Source: The list contradicts itself. The same line says “2015” and counts weeks from a day.
* How it was checked: Lines opened in all three. `calculateGestationAge` of OSCAR 19 was run alone: 1 January 2015 with a due date of 20 September 2015 gives 3, 1 March gives 11. The page itself was not run. New behaviour: the engine gives a day to the calculation only when the whole day is known (read). The package has a test for this in `rh-immune-globulin.test.js`; that file needs a browser, so we only read it. Since package commit b6e8293 such an injection is also numbered where it stands in the list.
* A difference between the old programs, seen on the way: OSCAR 19 takes “2015-3” as March 2015, “2015-13” as January 2016 and a word such as “soon” as an injection without a date, each without a message (`AddPreventionAction.java` 129–137, `PreventionData.java` 72–83; the check in lines 374–376 is switched off as a comment). We ran the functions that read the date, not the page. Original CARLOS refuses all three (`PreventionData.java` 113–122, read). The new form follows CARLOS and takes 2015, 2015-03 or 2015-03-09.

### COR-11 · Vascular tracker (`vascular-tracker`): waist, hip, waist/hip, heart rate, height and weight

* No date control for the six: OSCAR 19 `formVTForm.jsp` 1124, 1161, 1182, 1207, 1225, 1247; OSCAR Pro 1125, 1162, 1183, 1208, 1226, 1248; original CARLOS 1292, 1322, 1347, 1385, 1411, 1438. Blood pressure has one (1103, 1104, 1268).
* A missing date becomes today: OSCAR 19 and OSCAR Pro `FrmFormAction.java` 208–214, original CARLOS `FrmForm2Action.java` 322–327. Filed only on “exit”. Same value, date and comment are not filed twice: OSCAR 19 378–412, original CARLOS 585–621.
* In the native code: `ObservationForms.java` 241–246.
* Source: The form itself: it stores a date for each reading and has a check against entering the same reading twice, which the new date defeats.
* The ticks for the diagnoses have no date on the page either, so each “Save and Exit” files them with today. Only an equal entry of the same day stops it.
* How it was checked: Lines opened; the originals were not run. New behaviour: package commit bdc8ded, `vascular-tracker.test.js`, run by us, passed. For this row: “COR-11: weight and height of 15 January, opened again on 1 March”, “a diagnosis that the chart has is not filed again on another day …” and “a reading that is stored without a day is no reading of today after another edit …”.

### COR-12 · BC antenatal record 2003, 2007 and 2012: pages 2 and 3

* `var ret = checkAllDates(); ret = checkAllNumber();` throws the first answer away: OSCAR 19 `formbcarpg2.jsp` 383–384 and 399–400, `formbcarpg3.jsp` 377–378, `formbcar2007pg2.jsp` 362–363 and 378–379, `formbcar2007pg3.jsp` 346–347 and 362–363, `formbcar2012pg2.jsp` 164–165 and 180–181, `formbcar2012pg3.jsp` 350–351 and 366–367. Original CARLOS and OSCAR Pro have the same pairs. In `formbcarpg3.jsp` “Save and Exit” has the reverse order (393–394): there the date check works and the number check is lost.
* Dates are then read leniently: OSCAR 19 `UtilDateUtilities.java` 53–61 with `FrmRecordHelp.java` 169–182; original CARLOS `CachedDateFormats.java` (its comment says “lenient parsing”).
* Related, not corrected here: the 2008 newborn record has the same check switched off in its “Save” button (OSCAR 19 `formBCNewBorn2008pg1.jsp` 131–137, page 2 132–138, page 3 133–139). The native form refuses such dates as well.
* Source: The form's own check: it says “Invalid … in field …” and page 1 stops the save.
* How it was checked: Lines opened in all three. Run in OSCAR 19 Stable 2026 build 5040 (BC, made-up patient) for the first ultrasound date of the 2012 record: for 30/02/2026 the page said “Invalid day in field ar2_1USoundDate”, asked “Are you sure you want to save this form?” and stored 2026-03-02. In the same way 02/14/2026 was stored as 2027-02-02. The other pages, CARLOS and OSCAR Pro were not run.

### COR-13 · BC antenatal record 2020: due date from the last menstrual period

* `calDate.getTime() + (280 * 86400000)` with the time of day at midnight: OSCAR 19 `js/formBCAR2020Record.js` 954–956, original CARLOS 983–985, OSCAR Pro 965–967.
* Source: American College of Obstetricians and Gynecologists, Committee Opinion 700, Methods for Estimating the Due Date, May 2017, page 1: “By convention, the EDD is 280 days after the first day of the LMP.” https://www.healthcare.uiowa.edu/familymedicine/fpinfo/OB/OB2017/ACOG%20redating%20gestational%20age.pdf
* Source: The 2003 edition of the form counts calendar days.
* How it was checked: Lines opened in all three. Replayed in node: in Toronto and Vancouver time 84 start days of 2025 (10 March to 1 June) are one day early; in Regina none. By the time zone data on this machine British Columbia no longer changes its clocks from 2026 on, so there only older records are affected.

### COR-14 · BC antenatal record, all four editions: gestational age button

* `var offset;` gets a value only when the difference is above 0: OSCAR 19 `js/formBCAR2020Record.js` 1033–1045, original CARLOS 1062–1074, OSCAR Pro 1043–1055.
* Source: Eurostat glossary, Gestational age (definition of the World Health Organization): “Gestational age is expressed in completed days or completed weeks”; 280 to 286 completed days count as 40 weeks. https://ec.europa.eu/eurostat/statistics-explained/index.php?title=Glossary:Gestational_age
* How it was checked: Lines opened in all three; replayed in node.
* The editions 2003, 2007 and 2012, `calcWeek`: OSCAR 19 `formbcarpg2.jsp` 692 and `formbcarpg3.jsp` 686, `formbcar2007pg2.jsp` 674 and `formbcar2007pg3.jsp` 658, `formbcar2012pg2.jsp` 721 and `formbcar2012pg3.jsp` 662; original CARLOS 746, 740, 737, 719, 780 and 776; OSCAR Pro 694, 688, 676, 660, 723 and 664. It was replayed in node for one page of each edition in the three programs: six days before the first day gives “-1w+-6”, the first day “0w+0”, ten days later “1w+3”.

### COR-102 · BC antenatal record 2003, 2007 and 2012: due date behind the gestational age

* `calcWeek`, lines as in COR-14. The first day of the pregnancy is written into the script when the page is made, from the stored due date (OSCAR 19 `formbcarpg2.jsp` 693–701). The box `c_EDD` stands on the same page and can be changed (1166). Without a stored due date the function is empty.
* BMI of a visit, 2012: `calcBMI` reads the hidden box `height`, which holds the saved `c_ppHt` (OSCAR 19 `formbcar2012pg2.jsp` 692 and 952, `formbcar2012pg3.jsp` 272 and 817; OSCAR Pro 694 and 954, 274 and 819; original CARLOS 746 and 1148, 408 and 1001). The box for the height stands on the same two pages and can be changed (OSCAR 19 1522 and 1386). In the 2007 edition the height stands only on page 1, so the two numbers cannot differ there. The 2003 edition has no BMI of a visit.
* Age at the due date, 2007 and 2012: `calcAgeAtEDD` uses the saved due date (OSCAR 19 `formbcar2007pg1.jsp` 513, `formbcar2012pg1.jsp` 473; OSCAR Pro 515 and 474; original CARLOS 609 and 565). Page 1 has no box for the due date, so on that page nothing else was possible. The new form holds all pages together and takes the due date as it stands.
* The message: “The EDD holds no valid date (dd/mm/yyyy), so the gestational age was not calculated.” It is right for an empty box and for a text such as 31/02/2027. The date of the visit has the same message.
* Source: The form contradicts itself: the age and the due date on the same page do not belong together.
* How it was checked: Lines opened for one page of each edition in all three programs. Not run in a browser. The BMI of the example was calculated with both heights.

### COR-128 · BC antenatal record 2007 and 2012: total that does not agree with its answers

* An addition. The originals print the saved total and nothing else: `bcar1PrintCfgPg1_2007.txt` 201, `bcar1PrintCfgPg1_2012.txt` 481, `bcar2PrintCfgScores_2007.txt` and `bcar2PrintCfgScores_2012.txt` 34–37, the same in OSCAR 19, OSCAR Pro and original CARLOS.
* How such a total comes about: `pg1_tweakScore` is an open text box on page 1 (OSCAR 19 `formbcar2007pg1.jsp` 1998, `formbcar2012pg1.jsp` 2215), and the answers are on page 2. The total of the Edinburgh scale cannot be typed (`formbcar2012pg2.jsp` 2911, read-only).
* The sentences: “TWEAK: the recorded total is not the sum of the recorded answers.” and “EPDS: the recorded total is not the sum of the ten recorded answers.” They come only when all five or all ten questions are answered. The unfinished scale is Q-14.
* How it was checked: The rules were read in the package of both editions. The sentence on the screen stands beside each box of a total: TWEAK on pages 1 and 2, Edinburgh on page 2. It goes away when an answer is changed, because the total is then counted again. This was run with the tests of both editions in Node, without a browser.
* New behaviour: We looked at the paper of the new form, made by the print program of the state 13e1b5313cd with made-up answers: in both editions a saved TWEAK total of 5 stands with the sign † beside it, and the added page has the answers and the sentence “the recorded total is not the sum of the recorded answers”.
* A scale that is not finished has a sentence of its own, which is also an addition: “No answer to questions 9, 10, so the total is not complete.” for the Edinburgh scale and “Not every question of this scale is answered, so the total is not complete.” for the TWEAK (`behaviour.json` 798, 841 and 896 in both packages, read). The originals show the bare number: `formbcar2007pg2.jsp`, OSCAR 19 2671 and 2768, original CARLOS 3402 and 3518; `formbcar2012pg2.jsp`, OSCAR 19 2911 and 3008, original CARLOS 3639 and 3757. Whether the sum should stand there at all is Q-14.

### COR-103 · BC antenatal record 2003, 2007 and 2012: change of units

* `wtEnglish2Metric`: OSCAR 19 `formbcarpg2.jsp` 197, `formbcar2007pg1.jsp` 213, `formbcar2012pg1.jsp` 176, and on other pages; `htEnglish2Metric`: 209, 227 and 190; `convertWeightUnits`: `formbcar2007pg1.jsp` 346, `formbcar2012pg1.jsp` 304. Original CARLOS: 267, 301 and 255; 280, 316 and 268; 441 and 392. OSCAR Pro: 199, 215 and 177; 211, 229 and 191; 348 and 305.
* The check for a number stands in the height function, but it is switched off as a comment (OSCAR 19 `formbcarpg2.jsp` 221).
* Source: An empty box is not a weight of 0, and “NaN” is no measurement.
* How it was checked: The functions of the three programs were run in node with a stand-in page and gave the same results. Empty weight: “Are you sure you want to change  pounds to 0kg?”, then 0. Height 5'x: “NaN” after the same kind of question. Birth weight, change of unit: empty gives 0.000 and “about 3” gives NaN, both without a question.

### COR-15 · BC labour and birth summary, both editions: time from rupture of membranes to birth

* `calcRup`: OSCAR 19 `formbcbirthsummo.jsp` 402–411 and `formbcbirthsummo2008.jsp` 454–463; original CARLOS 429–438 and 487–496; OSCAR Pro 404–413 and 456–465.
* Source: Usual way to write hours and minutes; the form's own clock times have two digits.
* How it was checked: Lines opened in all three; replayed in node: 5:3.

### COR-16 · BC newborn record 2008, page 1: delivery type

* `getProperty("Section4DeliveryType", "Vacuum and Forceps").equals("")` has the two texts swapped: OSCAR 19 `formBCNewBorn2008pg1.jsp` 747, OSCAR Pro 749, original CARLOS 937. `Misc.getString` turns an empty column into an empty text (OSCAR 19 506–507), so the condition is true for every saved record without an answer.
* A new form is right, because the answer does not exist yet. The value is printed (`bcNB2008PrintCfgPg1.txt` 83).
* Source: The six other choices of the same list are written correctly.
* How it was checked: Lines opened in all three. The gap search tried the two cases in a small static page in Chrome.

### COR-17 · Health passport (`health-passport`): vaccine dates of a new passport

* The loop reads only type and date: OSCAR 19 `formbchppg1.jsp` 89–134 and `formbchppg2.jsp` 93–151. The list it reads has a `refused` value (OSCAR 19 `PreventionData.java` 313). The word “refused” does not occur in any health passport page of the three.
* Source: The prevention record itself stores that the vaccine was refused.
* How it was checked: Lines opened; not run.

### COR-18 · Best possible medication history (`bpmh`): “as needed” medicines

* `getHow` never uses `getPrn`: OSCAR 19 `BpmhDrug.java` 99–156 (the value is only stored, 287–292), OSCAR Pro 98–155 and 286–290. Original CARLOS: 319–337 and 478–484.
* Source: The prescription itself is marked as needed.
* How it was checked: Lines opened in all three; not run.

### COR-19 · BC antenatal record 2020, medical history: heart and blood pressure

* `toggleFieldRulesUnique([...])`: OSCAR 19 `js/formBCAR2020Record.js` 127 (function 361–374), OSCAR Pro 126, original CARLOS 149.
* Source: The paper form BCAR2020_pg1.pdf (PSBC 1905) prints three separate boxes without a restriction. The same page prints “(select one only)” in two other places: “ART: (select one only)” and “Primary route: (select one only)” for cannabis. In those two places the page has the same rule, and there it stays (OSCAR 19 `js/formBCAR2020Record.js` 119, 169 and 171).
* How it was checked: Lines opened in all three; text of the paper read.

### COR-20 · Best possible medication history (`bpmh`): reason for a medicine

* `drugReasonCode` and `dxCodeTranslations` are declared before the loop and never cleared: OSCAR 19 `BpmhFormHandler.java` 586–625, OSCAR Pro 440–466. Original CARLOS 654–686.
* Source: The stored reasons themselves.
* How it was checked: Lines opened in all three; not run.

### COR-89 · Text longer than its column

* The boxes have no `maxlength`. Laboratory requisition, oldest edition: `orn` (column of 12 characters), `paymentProgram` (4), `v_hepA`, `v_hepB`, `h_other`, `i_other` and `m_other` (20 each): original CARLOS `formlabreq.jsp` 472, 492, 627, 634, 713, 778 and 829, OSCAR 19 455, 475, 610, 617, 696, 759 and 807. ALPHA has the limit in original CARLOS, not in OSCAR 19.
* The CARLOS package sets `sql_mode = ""` (`debian/assets/mariadb/60-carlos-emr.cnf` 43). MariaDB then cuts the text and gives only a warning.
* Source: The form contradicts itself: the saved record and the text on the screen differ, and nobody is told.
* How it was checked: In original CARLOS, Ontario, with that setting, the boxes got a text 15 characters longer than the column in a browser. The save answered normally, without a message, and the stored text was cut. In OSCAR 19 Stable 2026 build 5040, Ontario, also run in a browser, the save again without a message. Internet access, hours a day (2 characters): 2.5 was stored as “2.”, 10.5 as 10. Hours a week (3 characters): 17.5 was stored as “17.”. Laboratory requisition, oldest edition: of three test names with 35 characters the first 20 were stored. In a second run “FAKE antibodies against measles” was stored as “FAKE antibodies agai”. Large text boxes: palliative care in OSCAR 19 and perimenopausal in original CARLOS got 270 characters in their large boxes and stored 255.
* Some of the boxes have a `maxlength`, but a longer one than the column. The list was made by a program from the pages and the schemas of both programs and checked by a second program: for each box the width in the schema, the limit on the page, and whether anybody can type into it. Boxes that are read-only, or that stand in a part of the page that is switched off, are not counted. CARLOS has 605 such boxes in 31 forms, OSCAR 19 has 779 in 34. Most hold 60 characters or more. The difference: palliative care, half of the BC newborn record 2008, ALPHA, and telephone numbers of the INR record and the letterhead, where CARLOS has wider columns or a limit on the page.
* Lines opened for the narrowest: TSH of the BC antenatal record 2007: `maxlength` 255 on the page, original CARLOS `formbcar2007pg2.jsp` 1523–1526, OSCAR 19 1298, column of 3 characters, `oscarinit_bc.sql` 2015. (The edition 2012 has a column of 10.) Annual health review, second edition: no limit on the page, OSCAR 19 `formannualfemaleV2.jsp` 341–361 and `formannualmaleV2.jsp` 336–351, original CARLOS 355–375 and 352–367, columns of 4 and 7 characters, `oscarinit.sql` 4736–4740.
* Annual health review, second edition, women and men, in a browser in original CARLOS, Ontario, with made-up patients: weight 102.5 was stored as “102.”, height 170.5 as “170.” and waist 101.5 as “101.”. The save gave no message. The form that was opened again and the printed page showed the cut numbers too. Whole numbers (72, 168, 84) and blood pressures (180/110, 120/100) were stored completely. OSCAR 19 was not run with this form.
* The cut of a TSH of 10.5 follows from the width of the column. It was not run.
* BC antenatal record 2003, type of an earlier delivery: the page itself offers “Vacuum and Forceps” and “Forceps Trial and C-section” (OSCAR 19 `formbcarpg1.jsp` 607 and 612), but the column holds 15 characters (`oscarinit_bc.sql` 1029). The editions 2007 and 2012 have 30. This is COR-177.

| Form | Boxes in CARLOS | Boxes in OSCAR 19 | Boxes of 30 characters or less |
| --- | --- | --- | --- |
| `2minwalk` | 6 | 6 | from 255 characters |
| `alpha` | 0 | 4 | `other1Name` 30, `other2Name` 30, `other3Name` 30, `other4Name` 30 |
| `annual` | 23 | 23 | `head` 30, `resp` 30, `cardio` 30, `gi` 30, `gu` 30, `skin` 30, `msk` 30, `endocrin` 30, `papSmears` 30, `smoking` 30, `alcohol` 30, `otc` 30 and 7 more |
| `annual-v2` | 59 | 59 | `weight` 4, `height` 4, `waist` 4, `BP` 7 |
| `bc-ar` | 6 | 6 | `pg1_disOtherSpec` 30 |
| `bc-ar-2007` | 7 | 7 | `ar2_labOtherTSH` 3 |
| `bc-ar-2012` | 6 | 6 | `ar2_labOtherTSH` 10 |
| `bc-birth-sum-2008` | 6 | 6 | `pg1_EDD` 10, `delDecisionMaternalPosition` 20 |
| `bc-inr` | 0 | 3 | `c_phone1` 20, `c_phone2` 20, `c_phone3` 20 |
| `bc-labourbirth` | 3 | 3 | from 255 characters |
| `bc-newborn` | 17 | 17 | from 200 characters |
| `bc-newborn-2008` | 93 | 173 | from 70 characters |
| `caregiver` | 4 | 4 | `dobYear` 4, `dobMonth` 2, `dobDay` 2 |
| `caregiver-sf36` | 37 | 37 | from 255 characters |
| `chf` | 2 | 2 | `spironolactone2` 10, `spironolactone3` 10 |
| `cost-questionnaire` | 6 | 6 | from 255 characters |
| `counseling` | 6 | 6 | `p_phone` 16, `p_birthdate` 30, `p_healthcard` 20 |
| `grip-strength` | 6 | 6 | `dom1` 5, `nonDom1` 5, `dom2` 5, `nonDom2` 5, `dom3` 5, `nonDom3` 5 |
| `intake-information` | 6 | 6 | `contact` 20, `howLongSmk` 20, `didHowLongSmk` 20, `weight` 10, `height` 10 |
| `internet-access` | 3 | 3 | `timeDaily` 2, `timeWeekly` 3 |
| `lab-req` | 7 | 7 | `orn` 12, `paymentProgram` 4, `v_hepA` 20, `v_hepB` 20, `h_other` 20, `i_other` 20, `m_other` 20 |
| `lab-req-2007` | 30 | 30 | `b_childsAgeDays` 20, `b_childsAgeHours` 20, `b_timeCollected1` 20, `b_timeCollected2` 20, `b_timeLastDose1` 20, `b_timeLastDose2` 20, `b_timeNextDose1` 20, `b_timeNextDose2` 20, `m_specimenCollectionTime` 15 |
| `lab-req-2010` | 32 | 32 | `b_childsAgeDays` 20, `b_childsAgeHours` 20, `b_timeCollected1` 20, `b_timeCollected2` 20, `b_timeLastDose1` 20, `b_timeLastDose2` 20, `b_timeNextDose1` 20, `b_timeNextDose2` 20, `m_specimenCollectionTime` 15 |
| `letterhead` | 8 | 10 | `p_phone` 16, `p_birthdate` 30, `p_healthcard` 20, `t_phone` 16, `t_fax` 16 |
| `mental-health` | 56 | 56 | `c_referredBy` 30, `a_specialist` 30, `a_aps1` 2, `a_aps2` 2, `a_aps3` 2, `a_apsOther` 30, `a_api1` 2, `a_api2` 2, `a_api3` 2, `a_apiOther` 30, `a_ampi1` 2, `a_ampi2` 2 and 43 more |
| `mental-health-form1` | 1 | 1 | from 255 characters |
| `mental-health-form14` | 1 | 1 | from 60 characters |
| `mmse` | 12 | 12 | `o_date` 1, `o_place` 1, `r_objects` 1, `a_serial` 1, `re_name` 1, `l_name` 1, `l_repeat` 1, `l_follow` 1, `l_read` 1, `l_write` 1, `l_copy` 1, `total` 2 |
| `pall-care` | 0 | 85 | from 50 characters |
| `perimenopausal` | 99 | 99 | `ageMenopause` 2, `ageHysterectomy` 2, `cm_cs` 30, `cm_vds` 30, `cm_other1` 30, `cm_o1` 30, `cm_other2` 30, `cm_o2` 30, `whenHrt` 20, `other1` 30, `other2` 30, `other3` 30 |
| `position-hazard` | 18 | 18 | from 500 characters |
| `self-assessment` | 3 | 3 | from 255 characters |
| `self-management` | 5 | 5 | `mentalStressScore` 10, `communicate1` 1, `communicate2` 1, `communicate3` 1 |
| `sf36` | 37 | 37 | from 255 characters |
* Requisition 2010, chosen letterhead: the order has 60 characters for the name of the clinic, 100 for the address, 40 for the city and 10 for the postal code. The address of a programme can have 255. `formlabreq10.jsp`, `switchProvider`: OSCAR 19 from 362, OSCAR Pro from 435, original CARLOS from 361. New form: the test “says what of a chosen letterhead the order cannot keep” passed when we ran it in Node.

### COR-100 · WorkSafeBC report (`bc-wcb`): empty date of injury

* A new report without a date of injury gets the date of the day when it is saved, `BillingmasterDAO.java`, `save(WCB)`: OSCAR 19 111–116, OSCAR Pro 113–114, original CARLOS 283–288 (there only for a new report). The column does not take an empty date, OSCAR 19 `oscarinit_bc.sql` 4356. (Its default is 0000-00-00 there and in CARLOS. In the database that the OSCAR 19 package installs it is 2000-01-01, `OscarBC19.sql` 17397, also for the date of birth, 17361, and the date of service, 17377. By our reading the program does not use the default, because it always sends a date.)
* The date goes into the claim, `WCBTeleplanSubmission.java`: OSCAR 19 333, original CARLOS 319.
* Source: The program contradicts itself. It has a message for this case, “Please enter a date of injury”, and two checks that would show it: OSCAR 19 `WCBForm.java` 996–997 and `WCB.java` 623–624, 775 and 874. The first check is never called. The others belong to the billing pages and see the report only after the date was filled in.
* How it was checked: Lines opened; the original programs were not run. New behaviour: package commit d14fa3f, three tests that begin with “COR-100:”. The form asks for both dates and suggests none. An old report without a valid date opens, says so and is not changed. A refused save keeps what was typed. The builder ran them with the other tests of the two forms in a browser, with a stand-in for the server: 58 of 58 passed. It was not run with a server or a database, and the two forms are not in a delivered version yet.

### COR-101 · Removed measurements that come back

* Before the form files a reading, it looks for an equal one, `write2MeasurementTable`: OSCAR 19 and OSCAR Pro `FrmFormAction.java` 376–411 (compared by a script, the same text), original CARLOS `FrmForm2Action.java` 585–619. It looks only in the table of the measurements. A removed reading is moved to another table, `measurementsDeleted`: OSCAR 19 `EctDeleteDataAction.java` 73–74, OSCAR Pro 76–77, original CARLOS `EctDeleteData2Action.java` 131–132. So it is not found, and the reading is filed again.
* Source: The program contradicts itself: the clinic removed the reading, and nobody entered it again.
* What counts as the same reading: patient, type, instruction, value, comment and day, whoever entered it. A reading that somebody entered by hand and that is equal in all these points counts as the same.
* What counts as “only repeats”: the answer was not changed since the window was opened or since it was last filed. When the clinician has changed any part of it in this window, it is filed.
* The message: “{0} of {1} was removed from the measurements and was not filed again. To record it, enter it in the measurements.” It names the measurement and the day.
* How it was checked: Lines opened in all three. Not run in the original programs. The new behaviour is in two parts of the engine, which were not in a delivered version when this was written: the rule (`MeasurementAppendOperation`, commit 8ec1e1a9b) and the look at what was changed in the window (`SaveService`, commit 901e2c6eb). We read both and their tests, `MeasurementOperationsTest` and `WriteRemarkUnitTest`, and did not run them.
* Not known: whether a clinic relied on the readings being filed again. This is question Q-62.

### COR-111 · Rh immune globulin: more than one open pregnancy

* The page shows the first entry of the list and sends its number with the save: OSCAR 19 `formRhImmuneGlobulin.jsp` 238–242 and 267. The save writes state and due date to it, `FrmFormRHPreventionAction.java` 134–145. The query gives no order, OSCAR 19 `WorkFlowDao.java` 62–72.
* Original CARLOS takes the first one too, `formRhImmuneGlobulin.jsp` 247–249, unless a link of the work list names the pregnancy, 250–257. OSCAR Pro is like OSCAR 19, page 244–245 and 270, save 134–145.
* Source: The form contradicts itself: it says “Current Pregnancy” and does not know which one it is.
* How it was checked: Lines opened. Not run.

### COR-105 · INR record: an INR without a date is replaced

* The page takes a row as free when its date has not ten characters, and writes the date and the INR of the new result into it: OSCAR 19 `formbcinr.jsp` 578–597, OSCAR Pro 580–599, original CARLOS 590–608. It does not look at the INR of the row. This is done only for a sheet that was saved before (`formId!=0`).
* Source: The form contradicts itself: a row with an INR is not empty.
* How it was checked: Lines opened in all three. Not run in the original programs.

### COR-106 · INR record: results that are left out

* Full sheet: the loop ends after 20 rows, and the results that are left are not shown, OSCAR 19 `formbcinr.jsp` 578–597.
* First group only: `getINRLabData` reads one group of tests for each report, `if (rs1.next())` and not a loop, `FrmBCINRRecord.java`: OSCAR 19 115, OSCAR Pro 114, original CARLOS 226. The query has no order.
* Order: the reports are read in the order of their numbers (`order by lab_no`, OSCAR 19 `FrmBCINRRecord.java` 104–138, original CARLOS 217–250), and the page takes them from the top. With a report of 28 February and then one of 20 February, row 2 gets 28 February and row 3 gets 20 February.
* Name of the test: the original takes everything behind the first “^” and compares it with “INR” letter by letter (OSCAR 19 122–124). An identifier such as `code^INR^system`, or “Inr”, was never offered.
* Report that names several patients: the original takes the first group of tests in the message, whoever it belongs to (OSCAR 19 112–116). It does not look at other charts.
* Rights: the original page asks for the right to read forms (`_form`), not for the right to read laboratory results (`_lab`).
* The notes of the new form name a result with date and value in these cases: the sheet has no free row; somebody without the right to write opens the sheet; the result is not newer than the latest date of the sheet and is not on it; the result is longer than the box. They name it without its value, but with the number of the report, when the report is also in another chart or names another patient, when the date cannot be read or lies in the future, and when there is no value.
* A result counts as being on the sheet when date and number agree. 2.5 and 2.50 are the same number. Another value on a day that is on the sheet is named.
* Source: The program looks for the groups of the whole report and then uses one of them.
* How it was checked: Lines opened in all three. Not run. In the new form the order and the note for a shared report were run by a second reviewer outside of a server. The notes were run with the 22 tests of the package in Node (`bc-inr.test.js`), without a browser. That “INR” is found in small letters, and the right to read, were only read in the source. Nothing was run against a database.

### COR-161 · INR record: corrected results

* The query asks for `observation_result_status='F'` and nothing else: `FrmBCINRRecord.java`, OSCAR 19 118, OSCAR Pro 117, original CARLOS 228. The column holds one letter (`oscarinit_bc.sql` 4684, OSCAR 19).
* Source: [HL7 table 0085](https://terminology.hl7.org/6.1.0/CodeSystem-v2-0085.html), code C: “Record coming over is a correction and thus replaces a final result”.
* New behaviour: the engine names the status of each result, commit 0928df19d. A result that is not finished or that the laboratory took back is left out. One with a status that the engine does not know is named without its number. The package uses this since its commits 89ae5ef and 72dfd44.
* The same commit reads the words “Final” and “Corrected”, which some laboratories file instead of the letter. The original INR record never reads the results of those laboratories, so this is no mistake of the original. No other form of the 61 asks for laboratory results in this way today.
* How it was checked: Lines opened in all three; the original was not run. We ran the 26 tests of `bc-inr.test.js` in Node, see Q-11. The tests of the engine (`LabResultsOperationTest`, `ChartLoadersIntegrationTest`) were read, not run by us.

### COR-134 · BC antenatal record 2007 and 2012: Edinburgh scale that fills itself with 0

* A browser sends nothing for a question without an answer. So the first save stores the ten answers as empty (NULL). The box of the total is sent as an empty text, and the database makes 0 of it in the column `ar2_EPDSscore int(5)`. The same happens to `ar2_tweakT int(2)`, the number of drinks.
* Every later save, of any page, begins with a copy of the last row. It reads an empty answer as an empty text and writes this text into the column `ar2_EPDS1` to `ar2_EPDS10 int(1)`. The database makes 0 of it. Copy: OSCAR 19 `FrmAction.java` 174–201, OSCAR Pro 198–226 and 248–255, original CARLOS `Frm2Action.java` 272–298. Reading and writing: `FrmRecordHelp.java`, OSCAR 19 78 and 200–203, OSCAR Pro 102 and 273–276, original CARLOS 143 and 376–379.
* The copy leaves out only names that belong to the saved page (COR-125). The answers of the scale begin with `ar2_`, so they are copied at a save of page 1, 2 or 3.
* 0 is a real answer of each question. The page therefore ticks it when the record is opened: OSCAR 19 `formbcar2007pg2.jsp` 793–849 and `formbcar2012pg2.jsp` 760–816, OSCAR Pro 795–851 and 762–818, original CARLOS 863–919 and 828–884.
* It needs a database connection that is not strict. All three programs are delivered with `jdbcCompliantTruncation=false`, and the CARLOS package has an empty `sql_mode` (`60-carlos-emr.cnf` 43). The runs were made with an empty `sql_mode`. A strict server was tried with OSCAR 19 on 22 December 2026 (`STRICT_TRANS_TABLES` and what goes with it): **no false 0 was stored, but the record could not be saved.** Page 2 failed at the first save when the total or the number of drinks was empty (total: both editions, drinks: 2012), and page 1 of 2012 at the second save, each time with an error page (HTTP 500) that names the column, and without a new row. A record with open questions that was saved more than once in OSCAR 19 therefore comes from a server that is not strict, and it can have the false zeros.
* Source: The record contradicts itself. The version before has no answers, and nobody gave any.
* How it was checked: a second reviewer ran the original programs in a browser, both editions, with a made-up patient and an empty `sql_mode`. We read the stored rows in both databases, and looked at the pictures except those for page 3 in OSCAR 19. For the later runs in OSCAR 19 (page 1 after an open question 10, and page 3 of 2007) we read the records of the runs and looked at one print: “9” as the total and 0 at question 10.

  | What was done | OSCAR 19 (Stable 2026 build 5040) | Original CARLOS |
  | --- | --- | --- |
  | Questions 1 to 9 answered with 1 point each, question 10 left open, page 2 saved twice | Question 10: NULL, then 0 | Question 10: NULL, then 0 |
  | The same first save, then page 1 saved | Question 10: NULL, then 0 | Question 10: NULL, then 0 |
  | The same first save, then page 3 saved | Not run | Question 10: NULL, then 0 |
  | Scale not touched, page 2 saved twice | Ten times NULL with total 0 and drinks 0, then ten times 0 | The same |
  | Scale not touched, page 1 saved twice | Ten times NULL, total and drinks NULL, then all of them 0 | The same |
  | Scale not touched, page 3 saved twice | Ten times NULL, total and drinks NULL, then all of them 0 | The same |

* With nine answers the total was 9 before and after. After the second save the page has “Never” ticked, without a message, and “Print All” prints 0 at question 10. An untouched scale is printed with ten zeros and “EPDS = 0”.
* The list of saved versions offers both versions. In original CARLOS they were opened from it: the version before has question 10 open, the later one has “Never”. This was not tried in OSCAR 19.
* OSCAR Pro: the same code, read, not run.
* New behaviour: package commits 369fd15 and d753fa7. The two package tests that end with “(COR-134)” open and save a record from each page, twice in turn, and leave question 10 open. We ran them for both editions, without a server or a database, and they passed. The marks at old answers: package commits e8680ae and 0c7ce7b for the screen, 78da425 for the paper. By the report of their author all tests of the two editions passed with the next version of the engine (77 and 79). The packages that we can run were built before, so we have not seen the marks.
* The query `review/edinburgh-scale-zeros.sql` was run on MariaDB 11.8.8, each list in a read-only transaction, in the tables of original CARLOS: with 46 made-up rows of 21 patients that cover each hint and each list, with an empty and with a strict `sql_mode`; the result was as expected and the same as in SQLite. Then with copies of the 16 rows from OSCAR 19 and of four rows from original CARLOS. List 2 found the open question 10 of both editions. List 1 found the untouched scales, with the hint A for the saves of page 1 and 3 and the hint B for page 2. Later the query ran without an error in the database of original CARLOS itself, with the rows of all six cases; it named the open question 10 of both editions. In SQLite the three lists were also compared with the rule itself, for 3000 made-up histories of the old program. There was no difference.
* What the query uses: each version keeps the page that was saved in `c_lastVisited`, OSCAR 19 `formbcar2007pg1.jsp` 875, `pg2` 934, `pg3` 803; `formbcar2012pg1.jsp` 884, `pg2` 941, `pg3` 806. OSCAR Pro 877, 936, 805; 886, 943, 808. Original CARLOS 971, 1066, 927; 1054, 1137, 990. The scale is on page 2 only. The new form writes the page that is open at the save, so this sign is good only for versions of an old program.
* Limits of the query: it takes all rows with the same patient and the same day of creation as one record, because the table has no better sign. The four test records of each edition in OSCAR 19 were started on one day, so they came out as one record; the hints above are from copies with a day for each record. It leaves out a question that had points in any version. It cannot show that somebody looked at a 0 later and found it right.
* A new installation of OSCAR 19 can lack the table of the edition 2012: `release/patch19.sql` 1748–1782 deletes `formBCAR` and `formBCAR2012` and their rows in the menu while they are empty. The first version of the query then stopped with an error and said nothing about the edition 2007 either. Now each edition is asked by itself. Run on MariaDB with the 46 made-up rows, with both kinds of `sql_mode`: the same 17 rows as before, and without the table 2012 the 3 rows of 2007.
* Other old forms keep answers in number columns too. That search is not finished.

### COR-166 · Rourke 2017 in original CARLOS: stored ticks that are not shown and get lost

* The page asks for the record with a whole number: `FrmRourke2017Record.java` 107, `rourke2017Dao.find(existingID)`. `AbstractDaoImpl.java` has two functions of this name, for an object (419) and for a whole number (424). `Rourke2017Dao.java` reads the ticks from `form_boolean_value` only in its own `find(Object)` (57–69). So the page gets the row of `formRourke2017` without any tick. Line 206 asks in the same way, for the growth chart, which uses no ticks. The PDF is made from the same reading (425–429).
* The page then sets “Not Discussed” at every question where it sees no answer: `formrourke2017complete.jsp` 502–553, called when the page opens. A save writes only what the page sends (`createBooleanValueMapFromFormProperties`, `FormRourke2017.java` 1933). The automatic save starts after a key or a change in the form (`forms-timed-autosave.js`).
* OSCAR 19 and OSCAR Pro have only the function for an object (`AbstractDao.java` 112 and 172), so the same line reads the ticks there. `Rourke2020Dao.java` of CARLOS has the function for a whole number (63).
* Which versions: a second reviewer read these lines in all 24 published pre-releases (2026.08.0-alpha1 to beta10) and at the head of `release/2026.08` on 21 December 2026 (9c9d87315): the fault is in all of them. We read 9c9d87315 and the state d09ece3da. By the source a visit that came from OSCAR 19 is concerned too, because its ticks are in the same table; that was not run. Corrected in `main` with f335a459eea (#7368), and in this pull request with ad03032a85f. The differences register has it as A05.
* Source: The program contradicts itself. The answers are in its own table, the page says that there are none, and Rourke 2020 of the same program and OSCAR 19 show them.
* How it was checked: a second reviewer ran original CARLOS (d09ece3da) in a browser, BC, with a made-up patient, and we read the log and the rows of the database. One visit with 233 answers and 203 times “Not Discussed”:

| Step | Stored afterwards |
| --- | --- |
| Opened | 233 answers in the database, none on the page |
| Printed | the paper has no mark; the same print of OSCAR 19 has 446 (counted by us in the two PDF files) |
| Left open for 35 seconds without a change, closed | no new version |
| Opened, nothing changed, “Save” | new version: no answer, 434 times “Not Discussed” |
| Opened, nothing changed, “Save and Exit” | the same |
| Opened, one word typed, nothing pressed | the same, by the automatic save after 20 to 30 seconds |
| The first version opened again | unchanged in the database, still without answers on the page |

* The same steps with Rourke 2020 in the same program kept all 225 answers. The same steps with Rourke 2017 in OSCAR 19 (Stable 2026 build 5040), with the same answers, lost nothing: the page showed all 233 answers, and the new versions after “Save” and after “Save and Exit” had the same 436 ticks as the first one. The paper before and after the save has 446 marks each. The typed word was not saved by itself there, because the script for it is missing in this build. We read the rows of the run and counted the marks.
* The CDS export reads the ticks directly from the table (`CdsExportRourkeChartComposer.java` 134–152), so it gives each version as it is stored: the first one with its answers, a later one without them. Read, not run.
* The corrected original page and the new form were not run by us for this. The test `Rourke2017ChoicesIntegrationTest` of this pull request reads the ticks through the page's way in; read, not run by us.
* The query: ten made-up cases on MariaDB 11.8, among them two patients whose versions alternate, a visit without a date of creation, a visit that was repaired, one that was repaired in part, a changed answer, a single real “Not Discussed” and rows of Rourke 2020 with the same number. It was also run, for reading only, on the database of the comparison: it lists the versions above with 233 lost answers. 2,000 versions with 868,000 rows took 53 and 36 seconds for the two lists on a busy machine.

### COR-155 · Rh immune globulin: reason “Other” without a text

* The page copies the text of the box beside “Other” into the reason, also when it is empty: `addRhInjection.jsp` OSCAR 19 206–207, OSCAR Pro 208–209, original CARLOS 215–216.
* Source: The page itself: “Other” is one of the nine answers.
* In OSCAR 19 as it is delivered, this window cannot save at all: the type “RH” is not in its list of preventions, and `AddPreventionAction.java` 357–360 refuses it (“Invalid Prevention Type”). Original CARLOS repaired this. A clinic with a list of its own can have such rows.
* How it was checked: Lines opened, not run. New form: read in the package (`behaviour.json`, command `addInjection`).

### COR-156 · Rh immune globulin: words of the reason

* Original CARLOS writes the translated words into the value, `addRhInjection.jsp` 302–317. The English words differ from OSCAR 19 too: “Antepartum” for “Antepartum (28 weeks)”, `oscarResources_en.properties` 12464; French 12779–12784. OSCAR 19 has fixed words, 289–305.
* Source: OSCAR 19, and the stored rows: the same reason under several names.
* How it was checked: Lines opened, not run. New form: the nine stored words are those of the page of OSCAR 19, read in the package.

### COR-136 · Rh immune globulin: injections that were not given

* `RhInjectionDisplay.jsp` asks only whether the state is “1”, refused. Everything else gets “Given By” and a name: OSCAR 19 59–68, OSCAR Pro 60–68, original CARLOS 100–107. The chart has four states, `PreventionData.java`, OSCAR 19 313: 0 given, 1 refused, 2 ineligible, 3 completed externally.
* Source: The program contradicts itself. The entry in the chart says “Ineligible” or “Completed externally”.
* How it was checked: Lines opened in all three. New behaviour: package commit 656e412, test “COR-136: that were not given are never called given (G42)”. The builder ran it with the other tests of the two forms in a browser, with a stand-in for the server: 58 of 58 passed. It was not run with a server or a database, and the two forms are not in a delivered version yet.

### COR-137 · Health passport: as needed, missing dose, places for vaccines

* The column “how often” gets `getFullFrequency()`, which has the frequency without “as needed”: `formbchppg1.jsp` and `formbchppg2.jsp`, OSCAR 19 and OSCAR Pro 85 and 88, original CARLOS 98 and 98. The method that adds “PRN” stands beside it in `RxPrescriptionData.java`: `getFreqDisplay()`, OSCAR 19 1448–1454, OSCAR Pro 1435–1441, original CARLOS 2161–2167.
* The dose is a number in the program. A dose that is not stored is 0. A prescription with free directions has 0 as well.
* Every entry of the preventions that has no row of its own went to “other vaccines”: page 1 line 126 and page 2 line 145 in OSCAR 19 and OSCAR Pro, 152 and 171 in original CARLOS. The list of preventions also holds examinations, for example PAP (OSCAR 19 `PreventionItems.xml` 579).
* A choice of the project: influenza, pneumococcal, Td, hepatitis A and hepatitis B are entered in their own rows also when the clinic’s list of preventions does not call them vaccines. The reason: in the public health list of original CARLOS (`PublicHealthPreventionItems.xml`), Pneu-C is switched off as a comment, and hepatitis A and B have no heading.
* Source: The program contradicts itself. The prescription says “as needed”, and the box on the form is for vaccines.
* How it was checked: Lines opened in all three. The package tests `health-passport.test.js` were run in Node by us without a browser, 20 of 20 passed (package commits 989f0b1 and c61ac5a). Nothing was run in the original programs.

### COR-138 · Lab requisition 2007 and 2010: who pays

* A preset writes any box that it names, `FrmLabReqPreSetDao.fillPropertiesByLabType`: OSCAR 19 from 46, original CARLOS `FrmLabReqPreSetDaoImpl.java` 50–66. It is called when a new order opens: `formlabreq10.jsp` OSCAR 19 122, OSCAR Pro 139, original CARLOS 119; `formlabreq07.jsp` 107, 113 and 106.
* The boxes are `psa_uninsured` and `psa_insured`: 2010 edition OSCAR 19 1169–1171, OSCAR Pro 1356–1358, original CARLOS 1247–1250; 2007 edition 1054–1056, 1060–1062 and 1142–1145. The 2010 edition also has `vitd_uninsured` and `vitd_insured`: 1183–1185, 1370–1372 and 1263–1266. The print map has a place for each of them.
* We found no such box in the Ontario presets that come with OSCAR 19 and CARLOS. Only a preset of the clinic itself can do it.
* Source: The form itself, “Specify one below”. That the patient is asked first is a decision of the project.
* The 2010 edition has no other box for vitamin D. The two boxes for the payment are the order.
* The new words. PSA: “The preset “{name}” has an entry about who pays for PSA. It was not used, because this is a decision of the patient. Choose “Uninsured test” or “Insured test” yourself.” Vitamin D: the same with “Uninsured” or “Insured”, and “Without a choice vitamin D is not ordered.” Beside two ticks: “Choose only one. The order cannot be printed with both.”
* How it was checked: Lines opened in all three; the originals were not run. New behaviour: package commits 78b5b34 and 251379f. We ran the unit tests of both forms, `lab-req-2007.test.js` (31) and `lab-req-2010.test.js` (38). All passed. For this row: the group “who pays for a test (G43)” in `requisition.cjs`. The 30 presets that come with original CARLOS for Ontario tick none of these boxes. The builder printed the papers of package commit 4b371dc from made-up answers with the committed print program of the new forms, not with a server: an order with both ticks was refused, for PSA in both editions and for vitamin D in 2010, each with the sentence above. We opened the paper with vitamin D “Insured” alone: one mark, at “Insured”.
* No choice for PSA: “PSA is ordered, but neither “Uninsured test” nor “Insured test” is chosen. Print the order without it?” (`psa-payment` in both packages, read). The original has no question before the print; its `confirm` is commented out (OSCAR 19 `formlabreq07.jsp` 134).

### COR-146 · Lab requisition 2007 and 2010: a saved order that contradicts itself

* Sex, 2010: the boxes `male` and `female` are hidden on the page, OSCAR 19 `formlabreq10.jsp` 663–666, OSCAR Pro 850–853, original CARLOS 678–681. The page shows only the text `sex`. The print map `labReqPrintEncounterForm2010.txt` has places for `male` and `female` (29–30, OSCAR Pro 30–31) and none for `sex`. For the wrong tick see COR-22.
* Birth date: the columns are `birthDate`, `patientBirthYear`, `patientBirthMth` and `patientBirthDay`. The page fills the three parts from `birthDate` each time it opens, also for a saved order: `formlabreq07.jsp` OSCAR 19 118 and 321–326, OSCAR Pro 124 and 327–332, original CARLOS 117 and 327–332; `formlabreq10.jsp` 133 and 409–414, 150 and 566–571, 130 and 406–411. The paper prints the three parts.
* The 2007 edition prints the text of the sex and has no ticks, so only the birth date concerns it.
* Source: The order contradicts itself. The correction only says so. It does not choose one of the two.
* How it was checked: Lines and print maps opened in all three; the originals were not run. New behaviour: package commits 78b5b34 and 4b371dc. We ran the unit tests of both forms, and all passed (32 and 40). For this row, in `requisition.cjs`: “tells two ticks, and a tick against the sex, on the page and before the print, and leaves the saved order as it is”, “says that a tick without a recorded sex cannot be verified, and prints it without a question” and the group “two dates of birth”. The papers of 4b371dc were printed in the same way as for COR-138, and we opened these: two dates of birth (both editions), the boxes as saved and the other date on an additional page; 29 February 2019 (both), as saved, on one page; ticks at F and M (2010), both on the paper; sex F with a tick at M (2010), the tick on the paper and the sex on an additional page. A tick without a recorded sex was not printed; the package test covers it.

### COR-167 · Lab requisition 2007 and 2010: saved tick for “fecal occult blood”

* The box is in a comment of the page: OSCAR 19 `formlabreq07.jsp` 962–963 and `formlabreq10.jsp` 1077, original CARLOS 1040 and 1145, OSCAR Pro 968 and 1264. The column `m_fecalOccultBlood` is there (OSCAR 19 `oscarinit_on.sql` 1562 and 2919). A save stores 0 for a tick that the page does not send, so the tick goes away at the next save.
* The paper of 2007: `labReqPrint07.txt` 115 puts a cross at 244,651, on the words “Specimen Collection Time”.
* Source: The form contradicts itself. The record has an answer that the page does not show, and the cross stands on other words.
* How it was checked: Lines opened, the original pages were not run. New behaviour: package commit 5e577ae, not published yet. The test “a stored tick for fecal occult blood is on no box: the page and the additional page name the test (COR-167)” passed for both editions when we ran it in Node.

### COR-168 · Lab requisition 2007 and 2010: chart number with its caption

* The page puts the caption in the language of the browser, a colon and the number into one box: `formlabreq10.jsp` OSCAR 19 634–642, original CARLOS 649–656; `formlabreq07.jsp` OSCAR 19 524–531. The column has 20 characters, the chart number of the patient up to 10.
* The captions: “Chart No.” (10 characters with the colon), French “No de dossier” in OSCAR 19 and “No dossier” in CARLOS, Spanish “Número de Expediente” (21 with the colon), Polish “Nr karty”, Portuguese “Nº do gráfico”. With the colon a number of 10 characters just fits in English (20). In French and Portuguese its end is cut, and in Spanish nothing of the number is left.
* When the record is read, only the caption in the language of the server is taken off: `FrmLabReq10Record.java` OSCAR 19 119–124, OSCAR Pro 118–123, original CARLOS 116–121; `FrmLabReq07Record.java` OSCAR 19 and OSCAR Pro 121–126, original CARLOS 114–119.
* Source: The number in the patient's chart, and the English page.
* How it was checked: Lines opened and characters counted, not run. New behaviour: package commit 5e577ae, not published yet. The tests “caption of a stored chart number (COR-168)” passed for both editions when we ran them in Node. A new order stores the English caption and the number; the captions of all five languages are taken off when an old one is shown.

### COR-139 · Vascular tracker: results without a ticked diagnosis

* `DMCheck` in `formVTForm.jsp` runs when the page opens and switches the boxes off: OSCAR 19 525–554, OSCAR Pro from 526, original CARLOS 597–625. A browser does not send a box that is switched off, so the new row has no value: OSCAR 19 `FrmFormAction.java` 239, original CARLOS `FrmForm2Action.java` 350.
* In OSCAR 19 and OSCAR Pro the script stops at the first box of the eye examination, because `iExValue` is not on the page (OSCAR 19 512). So the foot examination is switched off there, but not the eyes, HbA1c and counselling. Original CARLOS has the missing box and switches off all four.
* Source: The form contradicts itself. The older version has the result, and nobody took it away.
* How it was checked: Lines opened in all three; the originals were not run. New behaviour: Package commits bdc8ded and 268a2ff. We ran `vascular-tracker.test.js` in Node without a browser, 85 of 85 passed. For this row: “results that are stored without a diagnosis stay through another edit, no day is filled in and nothing is filed” and “a tick set again in the same window brings the answers back, typed ones too”.

### COR-140 · Vascular tracker: common date and comment

* `storeSMKSupportData` and `storeFTExamSupportData` in `formVTForm.jsp` copy the box into all findings at each save: OSCAR 19 272–303, OSCAR Pro from 273 and 287, original CARLOS from 247 and 261. For the eyes `storeEyeExamSupportData`: original CARLOS 318–329. In OSCAR 19 and OSCAR Pro this one stops (COR-144).
* Source: The stored data. A finding that nobody touched gets another date than the stored one.
* The words on the page: “Recorded with another date or comment:”, then one line for each finding. They are in English in all languages.
* How it was checked: Lines opened; the originals were not run. New behaviour: Package commits bdc8ded and 268a2ff. We ran `vascular-tracker.test.js` in Node without a browser, 85 of 85 passed. For this row: the group “G40: one box for the date or the comments of several findings”.

### COR-144 · Vascular tracker: date and comment of the eye examination

* `storeEyeExamSupportData` begins with a box for the date `iExDate`, OSCAR 19 `formVTForm.jsp` 346, and this box is not on the page. The script stops there, before it copies the date and the comment. The findings keep the date that the form gave them when it was begun: `FrmSetupFormAction.java` 233–237.
* For the same reason the question “Are you sure you wish to save and close this window?” does not come at “Save and Exit” (OSCAR 19 97–104).
* OSCAR Pro has the same script (345 and following) and no such box either. Original CARLOS has left the box out of the script (318–329).
* Source: The form contradicts itself. It asks for the date and the comment and then drops them.
* How it was checked: Lines opened in all three. Not run in the original programs. New behaviour: the package test “one date and one comment for smoking, feet and eyes, …” in `vascular-tracker.test.js`, run by us, passed (package commit 268a2ff).

### COR-141 · WorkSafeBC report: hidden parts of a saved report

* The line that would store the tick is switched off, `WCBForm.java`: OSCAR 19 and OSCAR Pro 183, original CARLOS 178. When the report is opened, the stored 0 is read back (OSCAR 19 252–253, original CARLOS 246–247), and `isformNeeded` in `formwcb.jsp` hides 23 rows (OSCAR 19 183–242 and 406, OSCAR Pro from 185 and 415, original CARLOS from 202 and 430). They appear when the report is opened from a bill whose service code needs the form.
* A report that is saved in original CARLOS has its tick, `WCBAction22Action.java` 822. A report from OSCAR 19 keeps the 0.
* Source: The stored answers.
* How it was checked: Lines opened in all three. New behaviour: package commit d14fa3f, test “COR-141: never hides a part of a saved report, and says why the tick is missing”. The builder ran it with the other tests of the two forms in a browser, with a stand-in for the server: 58 of 58 passed. It was not run with a server or a database, and the two forms are not in a delivered version yet.

### COR-142 · WorkSafeBC report: telephone number

* `ViewWCBAction.java` 87–89 with `Misc.java` 112–132, `phoneNumber` and `areaCode`, in OSCAR 19 and OSCAR Pro. The parts go to WorkSafeBC with the claim: `WCBTeleplanSubmission.java` 216–217.
* Original CARLOS reads the number first, `WcbContactPhone.java`, and splits 1-250-555-0123 correctly. A number that it cannot read as a full one is still cut. Its own test expects 555 and 0123 for 555-0123.
* Source: The number in the chart.
* How it was checked: Lines opened. The two examples were worked out by hand, not run. New behaviour: package commit d14fa3f, test “COR-142: splits a telephone number of ten digits, and shows any other instead of cutting it”. The builder ran it with the other tests of the two forms in a browser, with a stand-in for the server: 58 of 58 passed. It was not run with a server or a database, and the two forms are not in a delivered version yet.
* The telephone number of the employer is not touched by this. It is typed, not split.

### COR-104 · Boxes for whole numbers

* TWEAK: `ar2_tweakT` is `int(2)` in both editions, OSCAR 19 `oscarinit_bc.sql` 977 and 2501. The page does not check the box (`formbcar2007pg2.jsp` 2707, `formbcar2012pg2.jsp` 2947).
* Cost questionnaire: 21 columns `int(3)` or `int(5)`, OSCAR 19 `oscarinit.sql` 5417–5453. Intake information: `int(3)`, `int(4)` and `int(5)`, 6416–6461. Their check `isNumeric` lets a point through, `formScripts.js` 150–160.
* Source: The form contradicts itself when the stored number is not the typed one.
* Original CARLOS and OSCAR Pro have the same check, and `ar2_tweakT`, `visitNurse` and `nbCigarettes` are whole numbers there too.
* How it was checked: Lines opened. What the database stores was not run.

### COR-109 · Cost questionnaire: a deleted cost becomes 0

* `roundCost`: OSCAR 19 `formcostquestionnaire.jsp` 131–135, called when one of the three cost boxes was changed (316, 328, 340); original CARLOS 141–145, OSCAR Pro 132–136.
* Source: The form offers an empty box for a cost that is not known.
* How it was checked: Lines opened in all three. `Math.round` of an empty text was run in node: 0.

### COR-153 · Rh immune globulin and 16 study forms: ticks that OSCAR 19 did not show and then removed

* These record classes have a reading of their own. They show a tick only for a column of the type “TINY”: OSCAR 19 and OSCAR Pro, `Frm…Record.java`, line 98 in eleven of them; `FrmCESDRecord` and `FrmCaregiverRecord` 87, `FrmFallsRecord` 95, `FrmSelfAdministeredRecord` 97, `FrmRhImmuneGlobulinRecord` 111, `FrmSatisfactionScaleRecord` 138. The database driver that comes with them (`mysql-connector-java` 8.0.27 and 8.0.33) never gives this name. So the page gets “1” where it needs “checked”, and the box is empty.
* The save knows the right names of the type and writes 0 for every box that comes without a tick, `FrmRecordHelp.java` OSCAR 19 155–166.
* Every box of these 17 pages of OSCAR 19 takes its tick from this value. Counted by script, for example 28 in the Rh form, 80 in `cesd`, 200 in `fdi-function`.
* Original CARLOS reads the ticks with the right names: `FrmRhImmuneGlobulinRecord.java` 109–112, and `RehabStudyFormValues.java` for the study forms.
* Source: The record itself: the version before has the tick, and nobody took it away.
* How it was checked: a second reviewer ran OSCAR 19 (Stable 2026 build 5040) in a browser on 22 December 2026, with a made-up patient. `cesd`: an answer of question 10 was ticked and saved; the saved record opened without it; an answer of question 11 was ticked and saved; the new row has question 11 and no longer question 10. `caregiver`: the same with questions 1 and 2. We read the rows in the database and looked at the pictures. The server answered each save of `cesd` with an error page (HTTP 404), but the row was stored, see S03 in [stable-2026-differences.md](stable-2026-differences.md). For the other study forms except `caregiver`, `cost-questionnaire`, `intake-information` and `self-management`, the empty boxes had been seen on the older server, see S01 and S04 there. The Rh form was only read, and so was OSCAR Pro.
* New forms: the tests of `cesd` (17) and `caregiver` (21) open old records with ticks. We ran them in Node, outside of a server; all passed.
* Five more forms were run in OSCAR 19 (Ontario) on the same day by a second reviewer: `2minwalk` with 14 ticks, `falls-history` 25, `internet-access` 25, `risk-assessment` 54 and `treatment-preference` 7. All 125 were empty when the record was opened again. 45 of them were looked up after the next save, and each was stored as 0. Original CARLOS showed all of them, run with the same answers.
* Not seen in `bc-birth-sum-2008`, `bc-labourbirth`, `bc-newborn`, `bc-newborn-2008` (BC) and Rourke 2017 (Ontario), which were run in the same way. `bc-ar-2020` was not run for this yet.

### COR-145 · Number columns that make 0 of an empty box

* The boxes are sent as empty texts, and the program writes them into columns for numbers (`updateString`): `FrmRecordHelp.java`, OSCAR 19 200–203, called by `FrmSelfManagementRecord.java`, `FrmIntakeInfoRecord.java`, `FrmCostQuestionnaireRecord.java`, `FrmCESDRecord.java` and `FrmCaregiverRecord.java`. A database that is not strict makes 0 of it, as in COR-134. Original CARLOS writes “no value” instead, `RehabStudyColumn.java` 72–75.
* The columns, 51 in five forms:

| Form | Columns |
| --- | --- |
| `self-management` (14) | `ex1` to `ex6`, `exTime1`, `exTime2To6`, `mentalStressTimes`, `tangibleHelpScore`, `emotionalSupportScore`, `healthEducationHours`, `exercisePrgmHours`, `exercisePrgmScore` |
| `cost-questionnaire` (27) | `familyPhyVisits`, `specialistVisits`, `visitNurse`, `homeMaker`, `physiotherapist`, `therapist`, `psychologist`, `socialWorker`, `supportGroup`, `mealOnWheels`, `other`, `paidServiceHour1`, `paidServiceCost1`, `paidServiceHour2`, `paidServiceCost2`, `paidServiceHour3`, `paidServiceCost3`, `plannedHospAdmitted`, `plannedHospDays`, `nursingHomeDays`, `emergency911`, `emergency`, `emergencyAmbulance`, `walkin`, `itemCost1`, `itemCost2`, `itemCost3` |
| `intake-information` (7) | `nbpplInHousehold`, `ActPaidWk`, `ActUnpaidWk`, `ActVolunteering`, `ActCaregiving`, `nbCigarettes`, `didNbCigarettes` |
| `cesd` (1), `caregiver` (2) | `score`; `score1`, `SRBScore` |

* Source: The page itself: 0 is an answer of its own (“0 None”), and nobody chose it.
* How it was checked: a second reviewer ran OSCAR 19 (Stable 2026 build 5040) and original CARLOS in a browser on 22 December 2026, with a made-up patient and an empty `sql_mode`. One or two numbers were typed and the rest was left open, and the form was saved twice. OSCAR 19 stored 0 in the open number columns of the first three forms at the first save, original CARLOS stored nothing at both saves. In `cesd` and `caregiver` one answer was ticked and the totals were left empty; OSCAR 19 stored 0 in `score`, `score1` and `SRBScore` at the first save. We read the stored rows. Original CARLOS was not run with these two, and OSCAR Pro was only read.
* The new forms store only what was entered. We ran this for the five forms in Node, outside of a server.
* The scores of the self-management form with empty answers are question Q-37. A deleted cost is COR-109. Boxes that take a fraction are COR-104.

### COR-97 · SF-36, patient and caregiver: “Bathing and dressing yourself”

* The box of the page is called `Q3jesLot`, the column and the reading of the record `Q3jYesLot`. The program stores only what has the name of a column. OSCAR 19 `formSF36.jsp` 538–539 and `formSF36caregiver.jsp` 536–537, column in `oscarinit.sql` 10089 and 10308; original CARLOS 574–575 and 595–596, column in `V1__baseline_schema.sql` 8022 and 8239; OSCAR Pro 538–539 and 537–538, column in `oscarinit.sql` 5189 and 5407. No other file of these programs uses the wrong name. The other two boxes of the question have the right names.
* The differences register has this as S02.
* Source: The form contradicts itself: it shows the box from another name than the one it sends.
* How it was checked: Lines opened in the three programs, so it happens in all three. The save was not run in the original programs.

### COR-121 · Immunizations and allergies: “Print”

* The button is a submit button with `onclick="javascript:window.print();"` and returns nothing, so the browser sends the page after printing: OSCAR 19 `formimmunallergy.jsp` 324–325, OSCAR Pro 320–321. The hidden `submit` stands on “exit” (312 and 308), and the program saves a new record before it looks at this word (OSCAR 19 `FrmAction.java` 193–207). Original CARLOS made it a plain button, 330–332.
* No other form of OSCAR 19 or OSCAR Pro has this button; their pages were searched for it. The letterhead has another one that saves too: OSCAR 19 `formConsultant.jsp` 233 and 279–309, OSCAR Pro 236 and 282–315. The function writes “save” into the hidden box, prints, asks, and gives the answer back to the button, so “OK” sends the page. Original CARLOS always gives back “no”, 329–365, and its comment names this mistake.
* Source: The button says “Print”. Original CARLOS corrected it.
* How it was checked: Lines opened in all three; the programs were not run. In the new form the button was tried in a browser by its builder: it prints, sends nothing and leaves the page open.

### COR-95 · A calendar that changes the typed date

* The cause: in original CARLOS `share/calendar/calendar-setup.js` starts a ready-made calendar (flatpickr 4.6.13) on the date box and lets people type into it (`allowInput: true`, 161). When one leaves the box, the calendar reads the text again and writes its own result into the box. It reads leniently: it takes the parts that fit its pattern and counts on for a day such as 30 February. For the parts that it does not find it takes this year, January and the first day. When nothing fits, it empties the box.
* In OSCAR 19 the calendar writes into the box only when somebody chooses a date in it, `share/calendar/calendar-setup.js` 106–112. So the change came with the new calendar of CARLOS. A note in `calendar.js` (12) gives 8 April 2026 as its date.
* Source: The program contradicts itself. The date in the box is not the date that was typed, and nobody is told. OSCAR 19 keeps the typed text.
* How it was checked, original CARLOS, a box where the year comes first: the consultation date of the letterhead was run in a browser, Ontario, with a made-up patient. Nine texts were typed, and the box was read after leaving it:

| Typed | In the box after leaving it |
| --- | --- |
| 2026/02/14 | 2026/02/14 |
| 2026-02-14 | 2026/02/14 |
| 2026/2/4 | 2026/02/04 |
| 14/02/2026 | 2026/01/01 |
| 02/14/2026 | 2026/01/01 |
| 05/2026 | 2026/01/01 |
| 2026 | 2026/01/01 |
| 2026/02/30 | 2026/03/02 |
| unknown | empty |

* Two of these were also saved, and the stored row was read. 2026/02/14 was stored correctly, and 14/02/2026 was stored as 2026-01-01. There was no message, only the usual question before saving.
* The calendar code of original CARLOS was also run outside a browser, with a stand-in page. It gave the same nine results. It also changed a text that was already in the box when somebody only entered and left it. That was not seen in a browser yet.
* How it was checked, OSCAR 19 Stable 2026 build 5040, in a browser: letterhead, consultation date, and BC antenatal record 2012, last menstrual period and due date by ultrasound. Nine texts were typed into each box. In every case the typed text was still there when “Save” was pressed. The two boxes of the antenatal record have a check: 14/02/2026 and 4/2/2026 were stored correctly, and 02/14/2026, 30/02/2026, 2026/02/14, 2026-02-14, 05/2026, 2026 and “unknown” were refused with a message, with nothing stored. For the letterhead see COR-91.
* A box where the day comes first, original CARLOS and OSCAR 19 Stable 2026 build 5040, both in a browser, BC, with a made-up patient, on 22 December 2026: BC antenatal record 2012, last menstrual period and due date by ultrasound. Each text was typed into an empty box, the box was left, and the page was saved and opened again. Both boxes gave the same results, and the reopened page shows the stored date:

| Typed | Stored by original CARLOS | OSCAR 19 |
| --- | --- | --- |
| 14/02/2026 | 14 February 2026 | 14 February 2026 |
| 4/2/2026 | 4 February 2026 | 4 February 2026 |
| 02/14/2026 | **2 February 2027** | refused with a message |
| 30/02/2026 | **2 March 2026** | refused with a message |
| 2026/02/14 | **20 June 2026** | refused with a message |
| 2026-02-14 | **20 June 2026** | refused with a message |
| 05/2026 | **5 August 2027** | refused with a message |
| 2026 | **20 June 2026** | refused with a message |
| unknown | the box is emptied | refused with a message |

* Original CARLOS has a check for these two boxes as well. It does not help, because the calendar has already replaced the text, so the check finds a valid date.
* The box for the month and year of the first earlier pregnancy, same record, original CARLOS, in a browser: “May 2019” was kept and “5 May 2019” became “May 2019”. “05/2019”, “2019”, “2019/05” and “unknown” were removed from the box.
* More boxes with the day first, original CARLOS, in a browser, BC, 22 December 2026, stored rows read: `bc-inr` date started, `bc-birth-sum-2008` form date, `bc-newborn` form date and note date, `bc-newborn-2008` date of a note, `bc-ar-2012` first and second ultrasound. Between two and seven texts were typed into each. All results agree with the table above.
* Which forms: every box with this calendar was listed from the running pages of original CARLOS, BC, on 22 December 2026. A box counts when one can type into it. There are 492 in 15 forms:

| Form | Boxes | Order of the date |
| --- | --- | --- |
| `bc-ar` | 17 | day first; 5 with month and year |
| `bc-ar-2007` | 22 | day first; 5 with month and year |
| `bc-ar-2012` | 27 | day first; 5 with month and year |
| `bc-ar-2020` | 66 | day first |
| `bc-birth-sum-2008` | 10 | day first, 3 of them with a time |
| `bc-inr` | 21 | day first |
| `bc-labourbirth` | 9 | day first, 2 of them with a time |
| `bc-newborn` | 46 | day first |
| `bc-newborn-2008` | 42 | day first |
| `chart-checklist` | 107 | day first |
| `chf` | 8 | year first |
| `growth-0-36m` | 1 | year first |
| `health-passport` | 112 | day first |
| `letterhead` | 1 | year first |
| `rh-immune-globulin` | 3 | year first |

* Texts were typed in six of them: the letterhead, `bc-ar-2012`, `bc-inr`, `bc-birth-sum-2008`, `bc-newborn` and `bc-newborn-2008`. In the other nine nobody typed anything.
* Not affected: the boxes with this calendar in the growth charts, the WorkSafeBC report and the invoice are read-only (the invoice was only read in the source). Position hazard and the lab requisitions do not load the calendar.
* The new form: its page code was run outside a browser with the same nine texts for a date with the year first. The first three were accepted as 14 and 4 February 2026. The other six were refused with “Enter a valid date as YYYY/MM/DD.”, and the typed text stayed.

### COR-169 · BC labour and birth summary 2008: “Decision at” with a time that nobody entered

* The calendar of the box is set to show a time, although the format has only a date: original CARLOS `formbcbirthsummo2008.jsp` 1888–1895 (`showsTime: true`, `%d/%m/%Y`). The calendar of CARLOS (see COR-95) then writes date and time into the box. OSCAR 19 1585 and OSCAR Pro 1587 have the same setting, but their calendar leaves the typed text alone.
* The box takes 10 characters, but a script can write more. The column takes 20 (`delDecisionDate varchar(20)`). On paper the date begins at 90 and the box for the time (`delDecisionHrs`) at 165 (`bclb2008PrintCfgPg1.txt` 113 and 114).
* Source: The form's own box for the time, its own format, and OSCAR 19.
* How it was checked: a second reviewer ran both programs in a browser, BC, with a made-up patient. In seven cases original CARLOS stored the date with “ 00:00” and showed it so again; OSCAR 19 stored it as typed. We read the results and looked at the picture of the paper: in original CARLOS “04/11/2026 00:00” stands directly in front of the hours. New behaviour: package commit 615de30, not published yet; the test that ends with “(COR-169)” in `births-paper.test.js`: run by us in Node, passed.

### COR-123 · BC newborn record, edition before 2008: a time that nobody entered

* The table has five columns of the type `time`: `pg1_delRomBirthTime`, `pg1_routProEyeTime`, `pg1_routProVitTime`, `pg1_Time` and `ar2_9Test1Time`, OSCAR 19 `oscarinit_bc.sql` 2976 for the last one. No other form table has a column of this type.
* The program writes an empty box as an empty text (`updateString`), and a database that does not refuse such a text stores 00:00:00. Only dates have a rule that keeps them empty. OSCAR 19 `FrmRecordHelp.java` 200–203, original CARLOS 376–379, OSCAR Pro 273–276. The box shows the stored text again, and the print has it too, `bcnb2PrintCfgPg1.txt` 13.
* Source: The record states a time that nobody entered. The page's own check lets an empty box pass.
* How it was checked: In original CARLOS, in a browser, BC, 22 December 2026, with a made-up patient. Pages 2 and 3 were filled in and saved, without a time. All five columns of the stored row had 00:00:00, and the print of both pages says “TIME: 00:00:00”. We read the stored row and looked at the print. OSCAR 19 (Stable 2026 build 5040) was run in the same way on the same day: 00:00:00 in all five columns, and “TIME: 00:00:00” on paper. OSCAR Pro was only read.

### COR-125 · Ticks that could not be taken away

* A browser sends nothing for a box that is not ticked. The save action takes the last saved row, removes the answers of the page from it and writes in what the page has sent: OSCAR 19 `FrmAction.java` 169–204, OSCAR Pro 189 ff., original CARLOS `Frm2Action.java` 268–297. It knows the answers of a page only by the beginning of their names, `pg1_` for page 1. A name that begins with the text of the hidden box `commonField`, here `ar2_`, is removed only when the page has sent it. So an old tick with such a name stays, and it is written into the new row (OSCAR 19 `FrmRecordHelp.java` 155–164).
* How many ticks, counted from the sources of the pages, the same in all three programs:

| Form | Ticks that stay | Where |
| --- | --- | --- |
| `bc-ar` | 50 of 123 | 46 risk factors, “No” and “Yes” of the HIV test and of the GBS screen |
| `bc-ar-2007` | 78 of 200 | 51 on page 1, 27 on pages 2 and 3 |
| `bc-ar-2012` | 80 of 203 | 51 on page 1, 29 on pages 2 and 3 |
| `bc-newborn` | 47 of 144 | pages 2 and 3, among them the signs of the examination and “Neonatal Death” |
| `bc-newborn-2008` | 264 of 264 | no name begins with the name of a page |

* `commonField`: OSCAR 19 `formbcarpg1.jsp` 629, `pg2` 810, `pg3` 805; `formbcar2007pg1.jsp` 874, 933, 802; `formbcar2012pg1.jsp` 883, 940, 805; `formbcnewbornpg2.jsp` 421, `pg3` 422. OSCAR Pro has them two lines further down. Original CARLOS 685, 931, 927; 970, 1065, 926; 1053, 1136, 989; 449, 446. `formBCNewBorn2008pg1.jsp` to `pg3` have no such box.
* Print: `FrmPDFServlet` reads the saved row and lays the answers of the page over it, so here too an empty box changes nothing: OSCAR 19 298–323, original CARLOS 419–444, OSCAR Pro 333 and 342. This concerns every form that prints without saving first and has ticks: the five above, `bc-birth-sum-2008` and `bc-labourbirth`. In OSCAR Pro also the three lab requisitions and the Mental Health Act forms 1 and 42, because their page asks for “printAll”. In OSCAR 19 and CARLOS the same pages ask for “printall”, which saves first. The position hazard form (`position-hazard`) prints without saving in CARLOS and OSCAR Pro.
* Source: The form contradicts itself: other ticks on the same page can be taken away.
* How it was checked: Lines opened in all three programs, and the names compared by a script. **Run in original CARLOS** with one tick or pair of each of the five forms, in the 2008 newborn record on two pages, and the same in OSCAR 19 (Stable 2026 build 5040). The tick stayed in the row and was there again when the record was opened. For the HIV test of `bc-ar` “No” was changed to “Yes”: both were stored and shown. OSCAR Pro was only read. The print was run in OSCAR 19 with `bc-ar`, `bc-newborn` and both pages of `bc-newborn-2008`: the tick was taken away on the page and not saved, and the cross was on the paper all the same. For the editions 2003, 2007 and 2012 the package has a test for the new form: tick, save, take away, save, and the paper before the second save. We ran it for 2007 and 2012 in Node, for all 78 and 80 ticks.

### COR-91 · Date boxes without a check

* The record class turns the text of a date column into a date with a lenient `SimpleDateFormat`, which accepts a month 14 or a day 30 February and counts on. A text that it cannot read is stored as empty. OSCAR 19 `FrmRecordHelp.java` 169–184 and `UtilDateUtilities.java` 53–61, original CARLOS `FrmRecordHelp.java` 345–360 with `CachedDateFormats`, which keeps the lenient reading on purpose. `FrmBCINRRecord` and `FrmBCAR2012Record` read the day first (`dd/MM/yyyy`) in both programs.
* Most pages check their dates first. The boxes meant here are those that no page checks and into which one can type:

| Form | Boxes | Order | CARLOS | OSCAR 19 |
| --- | --- | --- | --- | --- |
| `bc-ar-2012` | `ar2_2USoundDate`, `ar2_3USoundDate`, `ar2_4USoundDate` (pages 2 and 3) | day first | not checked | not checked |
| `bc-birth-sum-2008` | `pg1_formDate` | day first | not checked | not checked |
| `bc-newborn-2008` | the 12 dates of the notes in section 13, pages 2 and 3 | day first | see below | see below |
| `counseling` | `formCreated`, a visible box with the remark “do not change formatting” | day first | not checked | not checked |
| `letterhead` | `consultTime` | year first | not checked | not checked |
| `mental-health` | `c_referralDate`, `a_formDate` | year first | not checked | not checked |
| `bc-inr` | `dateStart`, `repeat1` to `repeat20` | day first | checked | not checked |
| `chart-checklist` | all 107 dates | day first | checked | not checked |

* `bc-inr`: only `date1` to `date20` are read-only in OSCAR 19 (`formbcinr.jsp` 598–601). `repeat1` to `repeat20` can be typed (613–616). The check names boxes that are not on the page (335–351), stops with an error at the first one, and the form is saved. Original CARLOS checks both groups, 358–369.
* `chart-checklist`: the same foreign names in OSCAR 19 `formbcclientchartchecklist.jsp` 288–294. Original CARLOS checks all its dates, 312.
* `bc-newborn-2008`: “Save” checks no date on any page; the check is switched off (page 3: OSCAR 19 `formBCNewBorn2008pg3.jsp` 133–147). “Save and Exit” checks the dates of the three notes on page 2 and of note 1 on page 3. The other eight are not checked: the check of page 3 names `Section13Note2DatePg2` instead of `Section13Note2DatePg3` and stops there (OSCAR 19 338–350, OSCAR Pro 340–352, original CARLOS 358–370). So note 2 **and note 3** of page 3 are not checked. “Date resolved” of the notes is named by no check.
* Nothing to correct in `growth-0-36m`, `growth-charts`, `intake-information`, `invoice`, `lab-req`, `lab-req-2007`, `lab-req-2010`, `mmse` and `risk-assessment`: no page checks their dates either, but nobody can type into them. They are read-only or hidden, and are filled by the program or by the calendar. The calendars of the growth charts and the invoice write the order that the record reads.
* How the additions were checked: lines opened in OSCAR 19 and original CARLOS, in OSCAR Pro only for the newborn record, the INR record and the checklist. The page's own functions of the newborn record, page 3, were run outside a browser with made-up values, in the three programs with the same result: 31/02/2026 in note 1 is refused by “Save and Exit” and accepted by “Save”; in notes 2 and 3 it is accepted by both. The conversion with the year first was run in Java as in the record class: 14/02/2026 gives 0019-08-19, 2026/02/30 gives 2026-03-02, 2026/2 gives empty. Three of these forms were later saved in a browser, see the last point.
* Source: The stored date is not the date that was typed.
* How it was checked: Typed in a browser into OSCAR 19 Stable 2026 build 5040 (BC, made-up patient), then the stored row was read. “Date Started”: 14/02/2026 was stored correctly, 30/02/2026 as 2026-03-02, 2026/02/14 as 0019-08-19, 02/14/2026 as 2027-02-02, 05/2026 as empty, with no message. Second ultrasound date: the same first four results, with only the usual question before saving. OSCAR Pro was not run.
* Later runs in a browser, Ontario, with made-up patients. Letterhead, OSCAR 19, nine texts: 2026/02/14, 2026-02-14 and 2026/2/4 were stored correctly, 14/02/2026 as 0019-08-19, 02/14/2026 as 0008-08-18, 2026/02/30 as 2026-03-02, and 05/2026, 2026 and “unknown” as empty, all without a message. Original CARLOS: referral date of the mental health form, 14/02/2026 as 0019-08-19; date of the counselling note, where the day comes first, 14/02/2026 correctly and 2026/02/14 as 0019-08-19. These two boxes have no calendar. In the letterhead of original CARLOS 14/02/2026 was stored as 2026-01-01, because the calendar had already changed the text, see COR-95. The other boxes of the table were read in original CARLOS, not run.
* Printing in the new form: the page asks first, “You can print the form as it is.”, and lists the answers that have to be corrected. The paper shows what was typed and says that it is not saved. A PDF that the server makes cannot show an impossible date; the page then offers to print the saved record or the pages as they are. This is by the report of the author of this change, with three automated tests. It is not checked by us.
* `adfv2` (three dates) and `immunallergies` (two): the page cuts the text at “/” and looks only at the first three pieces, OSCAR 19 `formadfv2.jsp` 243–284 and `formimmunallergy.jsp` 248–284, original CARLOS and OSCAR Pro the same way in `formadfv2.jsp` (252 and 230). We ran the check of the page in Node and the reading of the record class in Java, outside of the program: “2024//05” and “2024/05/” pass and are stored as empty; “2024/1/1/5” passes and is stored as 1 January 2024; “2024/001/5” passes and is stored correctly. The new forms refuse all four with a message.
* The other way round: the old page refused “2024-01-05” and a date with a blank behind it. The new forms take both as the same day. By a second reviewer no text that we know is stored as another day.

### COR-93 · BC newborn record 2008, page 3

* “Print” sets the target of the form to `createpdf` in a new window (`onPrint`), and only `reset()` sets it back. “Save and Exit” calls the date check first, which stops with the error above before `reset()`. The browser sends the form anyway, to `createpdf`, which only writes a PDF. The question before saving does not appear either. OSCAR 19 `formBCNewBorn2008pg3.jsp` 118–161, original CARLOS `formBCNewBorn2008pg3.jsp` 122–166; address of the print: OSCAR 19 `web.xml` 457–460.
* Source: The button says “Save and Exit”, and by their code pages 1 and 2 of the same form do save.
* How it was checked: The page's own functions were run outside a browser in the three programs, with the same result: after “Print”, “Save and Exit” sends the form to the print and not to the save; “Save” sends it to the save. Not seen in a browser and not with a database.
* No other of the forms has this: only here do both parts meet, a check that stops with an error and a print button that changes the target. In `bc-inr` of OSCAR 19 the print button is switched off (640).

### COR-126 · BC antenatal record 2007 and 2012: chart of the fundal height in the combined prints

* The address of the two buttons names one drawing and no number of pages: OSCAR 19 `formbcar2007pg1.jsp` 280 and 288, `formbcar2012pg1.jsp` 239 and 246, and the same on pages 2 and 3; OSCAR Pro 282 and 290, 240 and 247; original CARLOS 371 and 380, 320 and 328. `FrmPDFServlet` then counts one page (OSCAR 19 244–248, original CARLOS 367) and draws only on sheets up to that number (OSCAR 19 642–650, OSCAR Pro 672, original CARLOS 763). The address says `__graphicPage=2`, but the line of the program that looked at it is switched off as a comment (OSCAR 19 635, OSCAR Pro 665, original CARLOS 756).
* Sheet 1 of these prints is Part 1. In the 2012 edition the points fall into the area of the first examination, for 20 weeks and 20 cm beside the word “lungs”.
* Source: The print of the form contradicts itself: “Print” of Part 2 alone has the points in the chart.
* How it was checked: Lines opened in all three. The commands inside eight PDFs that OSCAR 19 Stable 2026 build 5040 and original CARLOS had printed for the 2007 edition were read: the pen of the chart is set on the first sheet of the combined prints and on none of their other sheets. These records had no fundal height. On 22 December 2026 both programs were run with the 2012 edition and a made-up height of 28 cm at 28 weeks, and we looked at the papers. “Print All”: a point on Part 1, in the section of the first examination, and an empty chart on Part 2. “Print” of Part 2 alone: the point is in the chart, a little too far to the right and too high (COR-92). The 2007 edition was not run with a height.
* New behaviour: We looked at the paper of the new form, made by the print program of the state 13e1b5313cd with made-up answers: in both editions, 2007 and 2012, a height of 28 cm in week 28 is in the chart of Part 2, and there is no point on Part 1, on both combined prints.

### COR-92 · BC antenatal record 2012: chart of the symphysis–fundus height

* `bcar2PrintGraphCfgPg1_2012.txt` lines 34–37 place 16 to 40 weeks on 129 points from x 63, and 11 to 40 cm on 139 points from y 745. OSCAR 19 and original CARLOS have the same lines.
* On the printed sheet (October 2011) week 16 is at x 67.3 and week 40 at 178.1; 15 cm is at y 729.7 and 40 cm at 616.5, measured at 600 dpi. The scales of the 2003 and 2007 editions fit their charts.
* Calculated from these numbers: 34 weeks and 34 cm is drawn at 36.0 weeks and 36.0 cm, 20 and 20 at 19.7 weeks and 21.1 cm, 40 and 40 at 43.0 weeks and 42.3 cm. The correct scale is x 67.3 with 110.8 points and y 747.8 with 131.3 points.
* Source: The printed grid of the form itself.
* How it was checked: A PDF was printed with OSCAR 19 Stable 2026 build 5040 and made-up visits; the point of 34 weeks and 34 cm lies on the grid line of 36 weeks. The calculation was made twice, independently. Original CARLOS and OSCAR Pro were read, not printed. OSCAR Pro has the same scale file and the same sheet as OSCAR 19, byte by byte.
* A second reviewer measured the sheet again, with the same result: 40 weeks at x 178.1 and 40 cm at y 616.6. The numbers of the original put them at 192 and 606. The new form draws from x 67.3 to 178.1 and from y 747.8 to 616.5 (`reports.json`, read).

### COR-90 · Grip strength: average of a hand

* `calScore` adds the three boxes and divides by three. An empty box makes the sum “NaN”, and the check before saving refuses a text that is not a number. Each box calls the function only for its own hand, so the average of a hand that nobody touches stays empty. OSCAR 19 `formgripstrength.jsp` 87–94, the same function in original CARLOS (96) and OSCAR Pro (88).
* Source: The form contradicts itself: it shows an average that is not a number and then refuses to save because of it.
* How it was checked: The original function was run in node: 30, 31, 33 gives 31.333…; 30, 31 and an empty box gives NaN; three empty boxes give NaN. In OSCAR 19 Stable 2026 build 5040, Ontario, the form was filled with the keyboard in five ways. One hand with three trials was saved, with the averages 31.66 and empty. One hand with two trials, both hands with two trials in the second, three trials and then a value typed and deleted in the other hand, and a single trial typed and deleted: each was refused with “Only numeric value is valid in the highlighted field(s)”, and nothing was stored. Original CARLOS, filled in the same five ways, gave the same averages, the same messages and the same stored values. The new form has not been run yet. OSCAR Pro was only read. An earlier version of this entry said that a patient with only one usable hand could not be recorded. That was wrong.
* Zero in front, and texts that are no number: the page gives each box to `eval`, which reads 010 as 8. The check before saving looks only for digits and points (`formScripts.js`, OSCAR 19 150–160). We ran both functions of all three programs in Node: 010, 10, 10 gives 9.333…; 010 three times gives 8; “1.2.3” or “.” in one box leaves the average as it was, and the check lets them pass. A second reviewer ran the new form with the same numbers: 10, and a refused save for “1.2.3” and “.”.

### COR-88 · BC labour and birth summary: elapsed times

* `calculateDiffDateTime` checks neither the dates nor their order before it writes. 1st edition: OSCAR 19 `formbcbirthsummo.jsp` 433–457, original CARLOS 463–487, OSCAR Pro from 435. 2008 edition, `formbcbirthsummo2008.jsp`: from 485, 521 and 487. A double click on six fields calls it (1st edition, OSCAR 19: `calc1` to `calc3`, `calcRup`, `calcLOS`, `calcPPLOS`, 373–428).
* Source: The form contradicts itself: a stage of labour cannot end before it begins, and a stay without a start has no length.
* How it was checked: The function of all three systems and both editions was run in node, with the same result six times. 13:03 to 08:00 of the same day: −6 hours, −3 minutes. No start: 1,108,178 hours. No end: −1,108,174 hours. 22:10 to 03:13 of the next day: 5 hours, 3 minutes, which is right. The double click itself was not tried in a browser.

### COR-182 · BC labour and birth summary: the night when the clocks change

* The same function as in COR-88. It gives date and time to the browser, and the browser moves a time that does not exist to one hour later and takes the first of two equal times.
* Source: On 8 March 2026 there was no time from 2:00 to 3:00 in British Columbia. That was the last change of the clocks there: the province has kept summer time since, so later dates have no such hour. [News of the time zone database](https://data.iana.org/time-zones/tzdb/NEWS), release 2026b: “British Columbia’s 2026-03-08 spring forward was its last foreseeable clock change, as it moved to permanent -07 thereafter.” A computer with an older time zone file still changes the clock in autumn 2026.
* How it was checked: The function of all three programs and both editions was run in node with the time of Vancouver, with the same result six times:

| Start | End | Result |
| --- | --- | --- |
| 02/11/2025 01:41 (this hour came twice) | 02/11/2025 01:54 | 0 hours, 13 minutes |
| 02/11/2025 00:41 | 02/11/2025 01:54 | 1 hour, 13 minutes |
| 02/11/2025 01:41 | 03/11/2025 10:00 | 33 hours, 19 minutes |
| 08/03/2026 02:30 (this time did not exist) | 08/03/2026 05:15 | 1 hour, 45 minutes |
| 08/03/2026 01:30 | 08/03/2026 03:15 | 0 hours, 45 minutes, which is right |

* New form: a second reviewer ran the package. It gave nothing for the first, second, third and fourth row, with a message that begins with “No complete date and time”. We read this message in both packages (`behaviour.json`).

### COR-87 · Medication history (`bpmh`): family physician

* `setFormBeanFamilyDoctor`: only type 3 has a branch of its own; every other type goes to `getProContactDao().find(…)`. OSCAR 19 `BpmhFormHandler.java` 396–409 (method from 352), OSCAR Pro 342–352, original CARLOS `BpmhForm2Handler.java` 448–463. `DemographicContact` 47–53: 0 provider, 1 patient, 2 contact, 3 specialist.
* The report named the outside specialists as the wrong list. It is the list of professional contacts; the specialists have the branch of their own.
* No result gives an error: the name is read from the result without a check, and the calling page of OSCAR 19 (`BpmhFormRetrieve.java`) catches nothing.
* Source: The same software: for a member of type 0 the care team page asks the provider table (original CARLOS `Contact2Action.java` 216 and `DemographicContactCreator.java` 128–131). The page that adds a member calls this type “Internal” (OSCAR 19 `procontact.jsp` 70).
* How it was checked: Lines opened in all three. The error was read, not run.

### COR-162 · Medication history (`bpmh`): numbers of another line

* `CaseNoteParser.getValue` goes through all parts of the note that are divided by commas and keeps the last one with the label: `P` for the telephone, `F` for the fax. It does not look at whose number it is. OSCAR 19 77–121, the same code in OSCAR Pro and original CARLOS (compared; comments and imports differ). It is asked for name, telephone and fax one by one: `BpmhFormHandler.java` OSCAR 19 424–426, OSCAR Pro 360–362, original CARLOS `BpmhForm2Handler.java` 477–479.
* Source: The note itself names the pharmacy before these numbers.
* How it was checked: The class of OSCAR 19 was run alone with five made-up notes. The note in the row gives “Dr. A” with 555-0121 and 555-0122. A physician without numbers of their own gets those of the pharmacy too. A note with the pharmacy alone gives no name, but its two numbers. The form itself was not run. By the source, the original finds no name when the note begins with the physician and has more than one line.
* New behaviour: engine commit 5a426bec3. By its author, `LookupOperationsTest` has eight notes for this, and seven of them fail without the correction. We read the code and did not run the test.
* The table keeps name, telephone and fax with each list (`formBPMH`, `oscarinit_bc.sql` 10–23), so an old list has what the program found on that day.

### COR-21 · BC antenatal record 2020, page 1: date of the Tdap vaccine

* OSCAR 19 `formBCAR2020pg1.jsp` 1485: the box named `…TDAPDate` is filled from `…FluDate`. OSCAR Pro 1419–1422 and original CARLOS 1826–1830 are right.
* Source: The stored column of the vaccine.
* How it was checked: Lines opened in all three.

### COR-22 · Lab requisition 2010: sex on a new order

* `else { props.setProperty("male", "on") }`: OSCAR 19 `FrmLabReq10Record.java` 93–98, original CARLOS 92–96. OSCAR Pro 93–97 is right.
* Source: OSCAR Pro already asks for M before it ticks male.
* How it was checked: Lines opened in all three.

### COR-23 · BC antenatal record 2020, page 1: biological father or donor

* OSCAR 19 `js/formBCAR2020Record.js` 202–205 (copy at 220–233), OSCAR Pro 200–203, original CARLOS 226–229.
* Source: The paper form has an empty box: “Biological father / donor: Surname, given name(s) OR ☐ Same as partner”.
* How it was checked: Lines opened in all three; text of the paper read.
* What is being corrected in the new form: a second reviewer ran the package. The partner's name was changed after the tick, and the father kept the old name. The original copies each change while the box is ticked (original CARLOS 253–255). Opening a record will change nothing.

### COR-24 · BC antenatal record 2003, 2007 and 2012, BC newborn record 2008: answers that CARLOS did not save

* Original CARLOS writes them in other letter case, and `FrmRecordHelp` matches names exactly: `formbcarpg1.jsp` 2024 `pg1_disVbac`; `formbcar2007pg2.jsp` 2970, `pg3` 2829, `formbcar2012pg2.jsp` 3132, `pg3` 2910 `ar2_topVbac`; `formbcar2007pg2.jsp` 1986 and following `pg2_fm1…`; `formBCNewBorn2008pg1.jsp` 1504 and 1509 `Section8Date`, `Section8Signature`.
* OSCAR 19: `formbcarpg1.jsp` 1927, `formbcar2007pg2.jsp` 2301, `pg3` 2169, `formbcar2012pg2.jsp` 2455, `pg3` 2203, `formBCNewBorn2008pg1.jsp` 1050 and 1052. Columns: `V1.0.1__bc_schema.sql` 327, 1191, 1209, 2037; `V1.0.6__restore_live_legacy_bc_tables…sql` 1456, 1458.
* Source: The database columns, the print maps and the OSCAR 19 pages use the same names.
* How it was checked: Names compared by a search in all pages named here and in the migrations; not run.

### COR-178 · BC antenatal record 2012, page 1: “Substance use”, box “No”

* The tag of the box `pg1_subUseNo` ends before the stored state is written: OSCAR 19 `formbcar2012pg1.jsp` 2227–2228, OSCAR Pro 2229–2230. Original CARLOS has the state inside the tag (2447–2448), and so has the box “Substance use” beside it in all three.
* A save drops all answers of the open page first and then takes what the page sends (OSCAR 19 `FrmAction.java` 134–149), so a box that was not shown is stored as not ticked.
* Source: The form contradicts itself: the answer is in the record and on the print list (`bcar1PrintCfgPg1_2012.txt` 285), and the page does not show it.
* How it was checked: Lines opened in all three. Read, not run.

### COR-25 · BC antenatal record 2020, page 1: first examination

* `getProperty("t_initialExamBP", "0")` and the three like it: OSCAR 19 `formBCAR2020pg1.jsp` 1905, 1912, 1919, 1926; OSCAR Pro 1844, 1851, 1858, 1865; original CARLOS 2363, 2373, 2383, 2393.
* Source: Nobody has a blood pressure or a height of 0; all other answers of the form start blank.
* How it was checked: Lines opened in all three.
* The saved record: a second reviewer saved a made-up record in original CARLOS (d09ece3da) with heart rate and weight empty. Nothing is stored for the two boxes, and the page showed 0 in both when the record was opened again. We read the rows and the values of the page. Later the second reviewer went on: another answer was changed and the record saved again. The page then sent 0 in all four boxes, by their report, and the next opening showed 0 in all four (we read the values of the page, not the stored rows).
* Run once more by the second reviewer in OSCAR 19 (Stable 2026 build 5040) and in original CARLOS, and the rows read by us in both databases: the first save with four empty boxes stored nothing for them, the reopened page had 0 in all four, and the save after another answer was changed stored 0 in all four.

### COR-26 · Vascular tracker (`vascular-tracker`): values outside the allowed range

* OSCAR 19 and OSCAR Pro `FrmFormAction.java` 162–164: `valid = validate(…)` in the loop, then `valid = ectValidation.isDate(…)`. Original CARLOS `FrmForm2Action.java` 252–260.
* Source: The form's own range checks and messages.
* How it was checked: Lines opened in all three; not run.

### COR-131 · Vascular tracker: numbers and dates that are none

* The checks use two functions of the Java language that accept more than they should. `isInRange` uses `Double.parseDouble`, which reads “5d” as 5 and “1e2” as 100: OSCAR 19 `EctValidation.java` 105, OSCAR Pro 106, original CARLOS 110. `isDate` uses `SimpleDateFormat.parse`, which stops at the first letter after the day and takes “26” as the year 26: OSCAR 19 163, OSCAR Pro 168, original CARLOS 167. It refuses only years above 9999.
* The reading is filed with the number as typed, and with the date that the same function reads: OSCAR 19 `FrmFormAction.java` 388–405, OSCAR Pro 388–405, original CARLOS `FrmForm2Action.java` 597–614.
* Source: The form's own messages, “is not in the range” and “is invalid”. A reading of a living patient cannot be from the year 26 or 1026.
* In OSCAR 19 and OSCAR Pro these checks had no effect at all for a reading, because of COR-26. There only the date of the visit could stop the saving.
* How it was checked: Lines opened in all three. The builder ran the two functions of OSCAR 19 as they stand with texts of this kind. What the database does with the year 26 was not tried. The new form was tried with Node, not in a browser: 5d, 1e2, 0x1p3, 2.5f and “0,08” are refused; .08, 2. and +0.08 are accepted, as before. For the date of the visit, 26-1-6, 1026-01-15, 1899-12-31 and 2026-01-15abc are refused when typed; a saved 26-1-5 that nobody changed is kept.

### COR-27 · Health passport (`health-passport`): influenza, hepatitis A and hepatitis B on a new passport

* OSCAR 19 `formbchppg1.jsp` 108, 117, 120 ask for Flu, HepA and HepB; its `PreventionItems.xml` 295, 348, 369 and `update-2024-09-14.sql` 6 and 10 use Inf, HA and HB. OSCAR Pro is consistent with itself; original CARLOS translates old names.
* Source: The same OSCAR 19 release renames the types in its own update script.
* How it was checked: Lines opened; not run.

### COR-86 · Vascular tracker (`vascular-tracker`): flu shot in the list of medicines

* OSCAR 19 `FrmSetupFormAction.java` 263 and 291 with `FrmToXMLUtil.java` 373–383, OSCAR Pro the same lines, original CARLOS `FrmSetupForm2Action.java` 296 and 335–350. The query is `BillingDao.findBillings` (OSCAR 19 93–122, OSCAR Pro 152–181, original CARLOS `BillingDaoImpl.java` 114–143): entities Billing and BillingDetail only.
* The report said that nothing is ever shown in Ontario. That goes a little too far: the separate page for flu billing (`dbAddFluBilling.jsp`, original CARLOS `FluBillingAdd2Action.java` 192–229) still writes to the old tables, so a shot billed there was shown. That is why both places must be searched.
* In OSCAR 19 and OSCAR Pro the same function also decides whether “flu shot done this season” is sent in the exported data (`FrmToXMLUtil.java` 133–135).
* Source: The same software: the flu report reads Ontario claims from the new tables (`RptFluReportData.java`, OSCAR 19 136, OSCAR Pro 143, original CARLOS 145).
* How it was checked: Lines opened in all three.

### COR-28 · Mental Health Act Forms 1, 14 and 42, chart checklist: impossible dates

* OSCAR 19 `formMentalHealthForm1.jsp` 266–279, `formMentalHealthForm14.jsp` 263–275, `formMentalHealthForm42.jsp` 267 and `formbcclientchartchecklist.jsp` 286–322; OSCAR Pro one or two lines later. A count of the controls shows that none of b_dateSigned, o_specimenCollectionDate, birFHR and birTimeDate1 to 5 exists on these pages; the checklist of OSCAR 19 has only pg1_formDate, so that one date was checked and the others were not.
* Source: The page has a date check whose field names do not exist on the page. The missing field stops the script with an error, and the browser then sends the form.
* How it was checked: Lines opened and field names counted by script in both. A comment in original CARLOS (`formMentalHealthForm14.jsp` 281–282) reports the same: every save threw an error and the form was sent unchecked. Not run.

### COR-157 · Mental health assessment: date of an old assessment

* `formmhassessment.jsp` puts today into `a_formDate` whenever it is empty, also in a saved record with answers: OSCAR 19 78–79, OSCAR Pro 80–81, original CARLOS 93–94. The outcome page and the referral page do not do this.
* Source: The date belongs to the assessment, not to the day on which somebody looks at it.
* How it was checked: Lines opened, not run. New form: `a_formDate` is offered for a page without answers (`behaviour.json`, read). A second reviewer read in the engine when an offer is taken over, and ran the page part.
* A new assessment that is saved from another page: any other answer of the same page is enough, and the offered date is stored with it. Engine commits 7f3cadc9221 (server) and a9831a4d77d (page). We ran the page part and the package test for this (package commit 6332f21) in Node; both passed. We did not run the part of the server.

### COR-163 · Self-assessment: name, sex and date of birth

* The boxes `name`, `sex` and `p_birthdate` are locked (`readonly`): `formSelfAssessment.jsp` OSCAR 19 115–117, OSCAR Pro 116–118, original CARLOS 122–126. A new record gets only the number of the patient and the date of the day, `FrmSelfAssessmentRecord.java` OSCAR 19 46–48, original CARLOS 51–53. The table has the three columns (OSCAR 19 `oscarinit.sql` 10562–10564).
* Source: The boxes ask for something that the program knows, and nobody else can fill them.
* How it was checked: Lines opened, not run. The new form had the three locked and empty as well. New behaviour: package commit 00e3b04, not in a published package yet. The test “takes name, sex and date of birth from the chart; these boxes are locked and nothing filled them before (COR-163)” passed when we ran it in Node, with made-up data.

### COR-158 · Text boxes that gain blanks

* The value stands on its own line between the two marks of the text box, or with a blank before or behind it, so the browser takes the white space as part of the text. OSCAR 19: `formbcbirthsummo2008.jsp` 1414–1416, `formlabreq10.jsp` 518–522, `formConsultant.jsp` 224–227, `formMentalHealthForm1.jsp` 511–513. OSCAR Pro has the same boxes (found by a search of the source). Original CARLOS: `formMentalHealthForm1.jsp` 552–554, `formlabreq10.jsp` 526–529, `formlabreq07.jsp` 425–428.
* In `bc-ar` the box `pg1_disOtherSpec` holds 30 characters, so there the end of a text can be lost soonest.
* Source: The stored text and the shown text differ, although nobody typed.
* How it was checked: a second reviewer ran OSCAR 19 (Stable 2026 build 5040) with `bc-birth-sum-2008`, `bc-labourbirth`, `bc-newborn`, `bc-newborn-2008`, `lab-req-2010`, `letterhead` and `mental-health-form1`, and original CARLOS with `mental-health-form1`. A text of 19 characters, for example, was stored with 20 after the next save without a change. We looked at the stored rows of `bc-birth-sum-2008` and `bc-newborn` in the database. `lab-req-2007`, `invoice`, `bc-ar` and the lab requisitions of original CARLOS were only read. Form 1 was run once more in both programs: a text of 485 characters in `observation2` had 486 after the next save, and an empty box was stored as one blank (rows read by us).
* New forms: we opened a text, an empty box and a text with old blanks in all boxes of the ten packages in Node, outside of a server. Each box had what was stored, and a save sent none of them.

### COR-29 · Counselling note (`counseling`): saved notes

* OSCAR 19 `formCounseling.jsp` 111–115, 125, 150–191 and `FrmCounselingRecord.java` 63–68; original CARLOS 115–119, 159–213 and 68–73; OSCAR Pro 151–185. The print uses the same names (`CounselingNotePrint.txt`). Letterhead: OSCAR 19 `formConsultant.jsp` 166–192.
* Source: COR-02 is the same decision for lab orders. The letterhead form of the same family already shows its saved values.
* How it was checked: Lines opened in all three; not run.

### COR-30 · Heart failure (`chf`): emergency visits at visits 2 and 3

* The boxes are named ervisits12 and ervisits13: OSCAR 19 `formchf.jsp` 1031 and 1034, original CARLOS 1071 and 1075, OSCAR Pro 1032 and 1035. Columns ervisits1 to 3: `oscarinit.sql` 11350–11352.
* Source: The database columns.
* How it was checked: Lines opened in all three.

### COR-31 · Heart failure (`chf`): self-management challenge

* The boxes are named challenge1 to 3: OSCAR 19 `formchf.jsp` 1145, 1148, 1151, original CARLOS 1194, 1197, 1200, OSCAR Pro 1146 and following. Columns: `oscarinit.sql` 11383–11385, varchar(60).
* Source: The database columns.
* How it was checked: Lines opened in all three.

### COR-32 · Lab requisition 2007: province of the health card

* The hidden field `province` is filled from `hcType`: OSCAR 19 `formlabreq07.jsp` 496–498, original CARLOS 519–521, OSCAR Pro 502–504. `hcType` is set only for a new order (OSCAR 19 `FrmLabReq07Record.java` 88, original CARLOS 82), and the table has no such column. Printed by `labReqPrint07.txt` 36.
* Source: The stored column.
* How it was checked: Lines opened in all three; not run.

### COR-33 · BC newborn record 2008, page 3: signature

* OSCAR 19 `formBCNewBorn2008pg3.jsp` 797, OSCAR Pro 799, original CARLOS 1060–1061. Section 9 on the same page reads its own column (OSCAR 19 496). Printed by `bcNB2008PrintCfgPg3.txt` 121.
* Source: The page's own column, which is also the one that is printed.
* How it was checked: Lines opened in all three.

### COR-34 · BC newborn record 2008, page 2: signature of the discharge examination

* Original CARLOS `formBCNewBorn2008pg2.jsp` 545 and 1031 both say Section9Signature. OSCAR 19 492 and 793, OSCAR Pro 494 and 795 have two names. Column: `V1.0.6…sql` 1577. Print: `bcNB2008PrintCfgPg2.txt` 16 and 137.
* Source: The column SIGNATURE and its place on the print.
* How it was checked: Names compared in all three.

### COR-35 · Letterhead, mental health referral, Mental Health Act Form 1: a new form

* The text is joined in the database: `CONCAT(…)` in OSCAR 19 `FrmConsultantRecord.java` 51, `FrmMentalHealthRecord.java` 46, `FrmMentalHealthForm1Record.java` 43; original CARLOS 55, 52, 48; OSCAR Pro 55, 46, 43. A NULL result becomes an empty text (OSCAR 19 `Misc.java` 506–507).
* Name with one part: the first and the last name are never NULL in the chart (`oscarinit.sql` 2669–2670), so the name is not lost, but the comma stays. Examples: OSCAR 19 `FrmAdfV2Record.java` 43 and `FrmLabReq07Record.java` 77, original CARLOS `FrmAdfV2Record.java` 66. The new forms join the parts that exist, in 24 packages.
* Invoice: telephone, two blanks, telephone at work, `FrmInvoiceRecord.java` 45 in both; the name in OSCAR 19 34.
* Source: MariaDB manual, CONCAT: “CONCAT() returns NULL if any argument is NULL.” https://mariadb.com/kb/en/concat/
* How it was checked: Lines opened in all three; not run.
* Mental health referral: the name of the referring clinician follows the same rule as the name of the patient. In both originals the two names are joined in the database, `FrmMentalHealthRecord.java` OSCAR 19 45 and 91, original CARLOS 51 and 95.

### COR-36 · Letterhead (`letterhead`): address of the referring doctor on a new letter

* OSCAR 19 `FrmConsultantRecord.java` 92 writes `t_address`, but the page and the column are `t_address1` (`formConsultant.jsp` 138 and 220, `oscarinit.sql` 5385). OSCAR Pro 96 is right.
* Source: OSCAR Pro and original CARLOS fill it.
* How it was checked: Lines opened.

### COR-150 · Letterhead: one referral number for several specialists

* The list is read by the number, ordered by last name, and the first entry is used: OSCAR 19 `ProfessionalSpecialistDao.java` 103–130 and `FrmConsultantRecord.java` 88–98, original CARLOS `ProfessionalSpecialistDaoImpl.java` 185–192 and `FrmConsultantRecord.java` 90–98. OSCAR Pro looks for the number anywhere in the stored number (`LIKE`), `ProfessionalSpecialistDao.java` 106–112.
* New form: `SpecialistDirectoryOperation.java` gives no entry when it finds more than one, and the page shows the sentence.
* Source: The number does not say which entry is meant, and the letter shows the choice of the program as if somebody had made it.
* How it was checked: Lines opened in all three, not run. The empty boxes and the sentence were run by a second reviewer outside of a server.
* The next version of the engine: the rule for one person with several entries and for hidden entries stands in `docs/native-forms/spec/operations.md`, `directory.specialist@1`, and in `SpecialistDirectoryOperation.java` of that version. “The same person” means the same name. When two entries differ only in the zeros of the number, the one that is written as in the chart is used. Read, not run by us. The page has no sentence yet for the case that only a part was filled in.

### COR-37 · BC newborn record 2003, pages 2 and 3: date of the page

* OSCAR 19 `formbcnewbornpg2.jsp` 564–566 and `pg3` 554–556, OSCAR Pro 566–568 and 556–558. Original CARLOS 604–606 and 590–592 are right.
* Source: The page's own column.
* How it was checked: Lines opened in all three. Run in OSCAR 19 on 22 December 2026 (Stable 2026 build 5040, BC, made-up patient): page 2 was saved with 1 November and page 3 with 2 December. The row had both dates. When the pages were opened again, both showed 22 December, the date of page 1. The next save was not tried.

### COR-38 · BC antenatal record 2007, page 1: “US performed”

* The tag before it is not closed, so the browser reads the tick box as a part of the date box: OSCAR 19 `formbcar2007pg1.jsp` 1470–1475, OSCAR Pro 1472–1477, original CARLOS 1624–1630. The checker of an earlier search said that OSCAR Pro and CARLOS have the box; they have the same error.
* Column: OSCAR 19 `oscarinit_bc.sql` 1783. Print: `bcar1PrintCfgPg1_2007.txt` 110.
* Source: The database column and the place on the print exist.
* How it was checked: Lines opened in all three; the piece of page was put through an HTML parser: one text box, no tick box.

### COR-179 · BC antenatal record 2007, pages 2 and 3: name of the doula

* The tag of the table cell is not closed, `<td<input type="text" name="pg2_doula" …`, so the browser makes one unknown element of it and no box: OSCAR 19 `formbcar2007pg2.jsp` 2410 and `formbcar2007pg3.jsp` 2278, OSCAR Pro 2412 and 2280. Original CARLOS is right (3095 and 2954), and so is the edition 2012 of OSCAR 19 (2650 and 2431).
* Source: The database columns `pg2_doula` and `pg3_doula` (`oscarinit_bc.sql` 2047 and 2049) and the place on the print (`bcar2PrintCfgPg1_2007.txt` and `bcar2PrintCfgPg2_2007.txt` 362) exist.
* How it was checked: Lines opened in all three; the piece of page was put through an HTML parser, which found no box. Not opened in a browser.

### COR-180 · BC antenatal record 2012, page 3: calendar icons

* The icons `ar2_2USoundDate_cal`, `ar2_3USoundDate_cal` and `ar2_4USoundDate_cal` are on the page: OSCAR 19 `formbcar2012pg3.jsp` 2305, 2327 and 2349, OSCAR Pro 2307, 2329 and 2351, original CARLOS 3023, 3046 and 3069. The list at the end of the page that starts the calendars names only the first ultrasound: OSCAR 19 2502–2521, OSCAR Pro 2504–2523, original CARLOS from 3173.
* Source: The icon of the first ultrasound date, right above, opens a calendar.
* How it was checked: Lines opened in all three. Read, not clicked.

### COR-39 · Best possible medication history (`bpmh`): “Prepared by” and “Prepared on”

* OSCAR 19 `BpmhFormHandler.java` 308–345 and `OscarAppointmentDao.java` 77–78 (newest first, only deleted ones left out); OSCAR Pro 278–303. The user cannot change the two texts (OSCAR 19 `formBPMH.jsp` 102–133). Original CARLOS `BpmhFormRetrieve2Action.java` 288, 525, 535–537.
* Source: The captions “Prepared by” and “Prepared on”; the family doctor has a separate place on the form.
* How it was checked: Lines opened in all three; not run.

### COR-40 · Best possible medication history (`bpmh`): word after the directions

* OSCAR 19 `BpmhDrug.java` 148–150 and OSCAR Pro 147–149 add `getCustomInstructions()`, a text into which `BeanUtils.copyProperties` (511 and 427) copies the yes/no value of `Drug.java` 121–122.
* Source: The stored value is a yes/no setting.
* How it was checked: Lines opened; not run.

### COR-41 · Counselling note (`counseling`): missing address part

* OSCAR 19 `formCounseling.jsp` 150–191, for example 159 and 167; OSCAR Pro 151–185 (`Encode.forHtmlAttribute(null)` gives “null”).
* Source: Java writes a missing value as “null”.
* How it was checked: Lines opened; not run.

### COR-42 · Vascular tracker (`vascular-tracker`): notes and comments

* OSCAR 19 and OSCAR Pro `FrmFormAction.java` 184–189 and 217 (`escapeSql`), then `updateString` in `FrmRecordHelp.java` 203, which needs no such change.
* Source: The typed text.
* How it was checked: Lines opened in both; not run.

### COR-43 · Most forms: a quotation mark (") in a one-line box

* The page writes the value without protection: `value="<%= props.getProperty("other1Name", "")%>"`, OSCAR 19 `formalpha.jsp` 380; the first quotation mark ends the box. A count of this way of writing: 125 form pages in OSCAR 19 and 144 in OSCAR Pro. Original CARLOS corrected most pages (for example `formalpha.jsp` 330), but not `form2minwalk`, `formadfv2`, `formannualfemale`, `formannualmale` and their V2 pages, `formcaregiver`, `formchf`, `formcostquestionnaire`, `formgripstrength`, `formimmunallergy`, `formintakeinfo`, `formmmse`, `formperimenopausal`, `formPositionHazard`, `formSatisfactionScale`, `formSelfAssessment`, `formselfefficacy`, `formselfmanagement` and three boxes of `formbcar2012pg1` (pg1_eddByUsGestWks, pg1_eddByUsGestDays, pg1_cvOrRespSpec).
* The comparison run on a running OSCAR 19 build 5040 saw it on ALPHA (four boxes), heart failure (27) and the three lab requisitions (6, 30 and 31). Its result file for ALPHA was read (first save complete, page “0941 É”, second save “0941 É”).
* Source: The stored text itself.
* How it was checked: Lines opened in all three, pages counted by script. The effect was seen by the comparison run on OSCAR 19; for OSCAR Pro and original CARLOS it is read, not run.

### COR-44 · BC antenatal record 2020: a page with many answers

* OSCAR 19 `oscarinit_bc.sql` 2521–2540 and lines 1517 and 1527 of `patch.sql` in package 5040: ``UNIQUE KEY `form_data` (`form_id`,`page_no`,`field`(20))``. Full key: OSCAR 19 `update-2021-10-20.sql`, OSCAR Pro `oscarinit_bc.sql` 5313–5331, original CARLOS `V1.0.6…sql` 138–158.
* `FrmBCAR2020Action.java` 187 and 193 store the answers in groups of 50, and each group is final on its own (`AbstractDao.java` 73–96). A search of the pages finds 30 groups of names with the same first 20 characters on page 1 (115 names), 17 on page 2 and one each on pages 3 to 5.
* The comparison run on build 5040 got the error 500 with “Duplicate entry '25-1-t_obHistoryLabourDur' for key 'form_data'” and found 51 of 155 answers stored on page 1; pages 2, 3 and 4 failed in the same way.
* Source: OSCAR Pro, original CARLOS and the OSCAR 19 update script of 2021-10-20 use the full name.
* How it was checked: Lines opened in all three, names counted by script. The effect was seen by the comparison run only.

### COR-171 · Large boxes with several lines, on paper

* CARLOS draws the answer of such a box with `PdfFonts.showTextAligned`: original CARLOS `FrmPDFServlet.java` 739 and `PdfFonts.java` 207–213. This calls a function of the PDF library that draws one line at one point, and what follows the first line break is dropped. OSCAR 19 (604) and OSCAR Pro (634) use `cb.showTextAligned`, which knows no line break and draws everything in one line.
* Since when: commit 7b43f223b3 of 24 October 2026 (#5175) replaced the call, to print characters that the standard typefaces do not have. We read the file on GitHub in 2026.08.0-alpha1, 10, 19 and 20 (old call), in beta2, 3, 5, 6, 7, 8 and 10 and on 22 December 2026 in `release/2026.08` and `main` (new call). By the source, paper from the alphas looks like that of OSCAR 19; not run.
* Which boxes: we compared the print lists of the forms with the large boxes of their pages, in OSCAR 19 and in original CARLOS. A box is concerned when its line in the list names no width and height. In the forms of this page these are `bcar1PrintCfgPg1.txt` (`pg1_curMedic`, `pg1_operationSpec`, `pg1_cvOrRespSpec`, `pg1_disOtherSpec`), `bcar2PrintCfgPg1.txt` and `Pg2` (`ar2_probComment`), `bclb2008PrintCfgPg1.txt` 247 and 249, `bcNB2008PrintCfgPg2.txt` and `Pg3` (`Section16Text`, `ProblemsrequiringFollowup`) and `PositionHazardPrint_pg2.txt` (`Nanotechnology`, `AdditionalNotes`).
* Source: The program contradicts itself: the record and the screen have all lines.
* How it was checked: a second reviewer ran original CARLOS (d09ece3da) with made-up patients: each box was filled with two or three lines, saved, opened again and printed. We read the stored rows and the text of the PDF files. All lines were stored and shown, and only the first one was on the paper, in all boxes except the two of the hazard form, which were only read. OSCAR 19 (Stable 2026 build 5040) was run for current medications, operations, the two boxes of the birth summary and page 2 of the newborn record: “FAKE-methyldopa 250 mg bidFAKE-insulin NPH 10 units hsFAKE-labetalol 100 mg bid”. The two calls were also tried alone with the PDF library of CARLOS, with the same result.
* Written in one line with commas, in “Current medications” of the antenatal record (original CARLOS, run by the second reviewer; we read the rows and the PDF files): 52 characters were all on the paper, the last ones in the next box; 83 characters too, from the middle of the second medicine on in the next box, and hard to read when that box has a text of its own; of 116 characters the last 19 were missing at the edge of the paper. The box is about 190 points wide. The other boxes were not measured.
* New behaviour: the packages of the birth summary, the newborn record and the hazard form give these boxes a height and wrap the lines. The five boxes of the BC antenatal record 2003 have none, and there the engine puts one blank in place of a line break (`MarkSheet.java`). Decided on 22 December 2026: these five get their own lines too, over the whole height of the box, and “; ” only where one line has room. Built in package commit 8555015, not published yet. The package test `several-lines.test.js` (commit 865ec73) asks for each of these boxes that the paper gets the whole answer, with room for its lines. We ran it, and it passed. No paper was looked at yet.
* Forms that a clinic has made itself (eForms) with a print list of their own use the same call (`EFormPDFServlet.java`), so they may lose lines too. They are not part of this work, and this was not run.

### COR-174 · Printed boxes with a fixed size, and the edge of the paper

* There are two causes in the same print program, in all three programs. **(a)** A box with a width and a height in the print list is filled with `ColumnText.setSimpleColumn … go()`; the lines that do not fit are dropped, and the answer of the function is not looked at: OSCAR 19 `FrmPDFServlet.java` 538–555, OSCAR Pro 568–585, original CARLOS 665–681. **(b)** A line without a width is drawn from its beginning on, also beyond the edge of the paper (612 points).
* The print lists are the same files in the three programs, compared for the forms named below, except the one of the laboratory requisition 2010 in OSCAR Pro.
* By a rough count of a script, 93 boxes in the print lists of these forms can drop a text of usual width, and about 500 lines can reach the edge. Many of them hold a number or a date and will never do so.
* Source: The program contradicts itself: the record and the screen have the whole answer.

| Form and box | Place in the print list | Tried text | On paper in OSCAR 19 | On paper in original CARLOS |
| --- | --- | --- | --- | --- |
| BC antenatal record 2012, type of an earlier delivery | `bcar1PrintCfgPg1_2012.txt` 161: 25 points, 2 lines | “Forceps Trial and C-section” (a choice of the form, `formbcar2012pg1.jsp` 935–953) | “Forceps Trial and” | “Forceps Trial” |
| the same | the same | “Vacuum and Forceps” | “Vacuum and” | “Vacuum and” |
| the same, current medications | 345: one line | three medicines, each on a line | the first | the first |
| the same, operations | 97: one line | “C-section 2019, appendectomy 2008, laparoscopic cystectomy 2015” | without the last | without the last |
| Mental Health Act Form 1, all six boxes | `mentalHealthForm1Print.txt` 15 and 16, `_2.txt` 2 and 3, `_3.txt` 6 and 7: 3 lines each | six lines | lines 1 to 3 | lines 1 to 3 |
| the same, `observation` | 15 | one text of 966 letters without line breaks | 387 letters | 352 letters |
| the same, `facts` | 16 | one text of 936 letters without line breaks | 338 letters | 296 letters |
| Laboratory requisition 2010, first “other test” | `labReqPrintEncounterForm2010.txt` 132: one line | “Hemoglobin electrophoresis, ferritin, transferrin saturation” | “Hemoglobin electrophoresis, ferritin, transferrin” | “Hemoglobin electrophoresis, ferritin,” |

* How it was checked: a second reviewer ran all texts of the table except the operations with made-up patients in OSCAR 19 (Stable 2026 build 5040) and in original CARLOS (d09ece3da). We read the saved records, which had the whole text each time, and the PDF files. The operations were calculated only, with the call of the print program, the numbers of the print list and the PDF library of each program (OpenPDF 1.3.30 with Helvetica, 3.0.5 with DejaVu Sans). OSCAR Pro was read, not run. In the BC antenatal record 2007 the box for the type of delivery is 56 points wide, and every choice was complete.
* Run by a second reviewer with made-up patients, and read by us in the PDF files: OSCAR 19 (Stable 2026 build 5040) printed the sources of three swabs on the laboratory requisition 2010 without their last word, `m_otherSwabsSource`, `m_chlamydiaSource` and `m_woundSource`, and two telephone numbers without their end.
* The edge of the paper, run in OSCAR 19 and in original CARLOS (d09ece3da), read by us in the PDF files: BC labour and birth summary 2008 and the older edition, initials for the sponge and needle count and two answers about oxytocin (`bclb2008PrintCfgPg1.txt` 188, 226 and 228); BC newborn record, edition before 2008, pages 2 and 3, the six dates of the referrals (`bcnb2PrintCfgPg1.txt` 116–126); BC newborn record 2008, among others `Section17OtherHospitalSpecifyPg3` (`bcNB2008PrintCfgPg3.txt` 133), which has room for about 19 letters in OSCAR 19 and 18 in CARLOS. “Victoria General Hospital” does not fit; this is calculated from the widths of the letters.
* CARLOS has the typeface DejaVu Sans in the paper, OSCAR 19 names Helvetica. DejaVu is wider, so about a tenth less fits into a line. On a computer that shows Helvetica with another typeface this can differ.
* New behaviour: each box of a package has a width and a smallest size of the letters (`reports.json`), and what does not fit goes to an added page. We looked at the paper of the BC labour and birth summary 2008, made by the new print program from the same made-up record: “(g) Sponge Count Correct Initials” and “(h) Needle Count Correct Initials” stand there with their whole text. The boxes for medications and operations of 2012 and four comments of the older newborn record (`pg1_phy4Comm`, `phy8`, `phy10`, `phy11`) had one line only, so a second line was joined with a blank; package commit 8555015 gives them the whole height. The package test `several-lines.test.js` covers these six boxes. We ran it, and it passed. The commit is not published, and no paper of it was looked at.
* COR-149 is the same kind of mistake in another print program, and COR-171 is another cause: there a line break ended the text.

### COR-113 · BC newborn record 2008: “Yes” and “No” on paper

* `bcNB2008PrintCfgPg1.txt` 126–137 puts each `…Yes` at 197 and each `…No` at 214. On the paper `bcNewBorn2008pg1.pdf` 197 is the box under “No” and 214 the box under “Yes”. The print list and the paper are the same files in all three programs (compared by checksum).
* On the screen “Yes” stands before “No”, and the names of the boxes agree with it: OSCAR 19 `formBCNewBorn2008pg1.jsp` 999–1031, OSCAR Pro 1001–1033, original CARLOS 1421 and following.
* Source: The headings of the paper itself. The differences register has this as N01. By its note the Stable 2026 server printed two sets of answers in the wrong columns.
* How it was checked: Lines opened. The places were laid over the paper and looked at. The print was also made again outside the program, with made-up answers: the drawing lines of `FrmPDFServlet.java` with the original print list, the original paper and the PDF library of build 5040. The program itself was not run for this. “Macerated: Yes” came out under “No”, and “IUGR: No” under “Yes”. Later, on 22 December 2026, original CARLOS was run in a browser, BC, with a made-up patient: all six answers were entered on the screen and printed. All six came out in the other box on the paper. **OSCAR 19 (Stable 2026 build 5040) was run in the same way on the same day, with the same result.** We looked at both papers side by side.

### COR-149 · BC antenatal record 2020: words left out on paper

* The box for the type of an earlier birth is 25 points wide and 13 high, with letters of 6 points: `BCAR2020_pg1.jrxml`, OSCAR 19 973–979, original CARLOS 643–647. The box for the education: OSCAR 19 404–410, original CARLOS 380–387. A text is cut where the box ends. The choices are a fixed list on the page, OSCAR 19 `formBCAR2020pg1.jsp` 912–914.
* Source: The saved record and the screen have the whole answer.
* How it was checked: We printed the original template of each program outside of the program, with made-up answers and with the library that belongs to it (JasperReports 7.1.0 for original CARLOS, 6.20.6 for OSCAR 19 and OSCAR Pro). All three gave the same. “C-section” came out as “C-”, “Vacuum and Forceps” as “Vacuum”, “Forceps Trial and C-section” as “Forceps”; “Trade or other certificate/ diploma (not Bachelors)” lost its last word. “SVD” and “Undergraduate university degree(s)” were complete. The programs themselves were not run for this.
* New behaviour: commit dec56a86f. By the report of its author the tests with every choice of both lists and with overlong texts passed, and a print without a long text has its words at the same places, except the rows of the five earlier births, which moved by half a point, and one comment. Run against the old program, 11 of the 18 new tests fail, also by this report. We did not run them.
* **For the reviewer:** 6 points are hard to read, see COR-120.
* What is being corrected in the new form: in the package the box prints only the answer itself, and the comment only the comment (`reports.json`, the five rows `t_obHistoryBirthMode…`). By a calculation of the second reviewer “Forceps Trial and C-section” gives “Forceps” and “More: (a)” in the box.

### COR-114 · BC newborn record, edition before 2008: printed page 3

* Page 3 prints with `bcnb2PrintCfgPg2.txt` (OSCAR 19 `formbcnewbornpg3.jsp` 84–93). That list names 28 boxes of page 2: `pg2_formDate` (25), `pg2_11Date1` to `pg2_11List13` (35–60) and `pg2_Signature` (127). It is the same file as the list of page 2, `bcnb2PrintCfgPg1.txt`. The page itself stores `pg3_formDate`, `pg3_11…` and `pg3_Signature`.
* The print program first reads the whole saved record and then adds what is on the page (OSCAR 19 `FrmPDFServlet.java` 299–323). So the saved date, notes and signature of page 2 appear. The print list and the paper are the same files in all three programs (compared by checksum).
* Source: The boxes of the page. The differences register has this as N05.
* How it was checked: Lines opened. The print was also made again outside the program, with made-up answers: the drawing lines of `FrmPDFServlet.java` with the original print list, the original paper and the PDF library of build 5040. The program itself was not run for this. With different texts for the two pages, only those of page 2 were on the paper. Later, on 22 December 2026, original CARLOS was run in a browser, BC, with a made-up patient: “Print” on page 3 printed the date, the date of the note and the notes of page 2. **OSCAR 19 (Stable 2026 build 5040) was run in the same way on the same day, with the same result.** We looked at both papers side by side. The notes of page 3 are in the record and on none of the papers.

### COR-154 · Lab requisition, oldest edition: health number that does not fit

* The column is `formLabReq.healthNumber varchar(10)`: OSCAR 19 `oscarinit.sql` 6600, OSCAR Pro 3557, original CARLOS `V1__baseline_schema.sql` 5281. No later script of CARLOS widens it. The editions 2007 and 2010 have 20.
* The page sends the whole number in a hidden box, `formlabreq.jsp` OSCAR 19 437–438, OSCAR Pro 439–440, and what the page sends replaces the record in the first print: `FrmPDFServlet.java` OSCAR 19 319–323, OSCAR Pro from 342, original CARLOS 441–444. A later print and a reopened order have only what the column kept.
* Source: The number in the patient's chart, and the first print of the same order.
* How it was checked: Lines opened, not run. A database that is not strict cuts the text; a strict one refuses the save. New form: package `lab-req`, `behaviour.json`, the number is cut to the width of the column (read). A second reviewer ran it with a made-up number of 12 characters: 10 on the page and on the paper.
* The rule was decided on 22 December 2026 for all forms and for health numbers, practitioner numbers, chart numbers and telephone numbers.
* The first part is built: the engine refuses a form that cuts a number that names a person (commit 944cb0fbe39, not in the pull request yet). The newer packages of all three requisitions leave the box empty and name the number. Their tests passed when we ran them in Node. The wider column is a step of the database (`V1.0.59.108`, engine commit fecd07ffdc4, not in the pull request yet; read, not run by us). The package still takes only 10 characters. So a longer number stays off the paper, with a notice, until the package is made again for the wider column.

### COR-45 · Lab requisition, oldest edition (`lab-req`): “Other” tests of haematology and immunology

* `labReqPrint.txt` has no place for h_other and i_other in any of the three. Screen: OSCAR 19 `formlabreq.jsp` 693–696 and 756–759, OSCAR Pro 695–698 and 758–761, original CARLOS 710–714 and 775–779. HTML print: original CARLOS `formlabreqprint.jsp` 467–469 and 529–531.
* Source: The paper newReqLab.pdf has the area “Other test, one per line”; the form's own HTML print shows both rows.
* How it was checked: Lines opened; the print map searched in all three. The question before the print was read in the package and in its browser test (`lab-req.test.js`). We did not run that test. The paper of package commit 4b371dc has the test at its place. The print program names it a second time on an additional page. The order is right, and the second mention is being taken out.
* The empty line of Microbiology: a box and a line without a caption, OSCAR 19 `formlabreq.jsp` 804–808 and `formlabreq07.jsp` 955–959. Its text was printed before too, so nothing was missing there. The questions are `m_otherSwabs-unticked` and `m_otherSwabs-unnamed` in `lab-req`, `m_blank-unticked` and `m_blank-unnamed` in `lab-req-2007` and `lab-req-2010`. Their tests passed when we ran them in Node.

### COR-118 · Lab requisition, oldest edition (`lab-req`), PDF: hepatitis A and B

* `v_hepA` and `v_hepB` are text boxes of up to 20 characters: OSCAR 19 `formlabreq.jsp` 610 and 617, `oscarinit.sql` 6627–6628. `labReqPrint.txt` 47–48 puts a cross in their place. The print list and the paper are the same files in all three programs (compared by checksum).
* The page for the browser prints the words, OSCAR 19 `formlabreqprint.jsp` 369 and 377, original CARLOS 386 and 394.
* Source: The form's own other print. This was question Q-46.
* How it was checked: Lines opened. The print was also made again outside the program, with made-up answers: the drawing lines of `FrmPDFServlet.java` with the original print list, the original paper and the PDF library of build 5040. The program itself was not run. The typed words were not on the paper.

### COR-46 · BC antenatal record 2012, risk sheet: “BMI over 30 (Obesity)”

* Screen “BMI over 30 (Obesity)”: OSCAR 19 `formbcar2012pg1.jsp` 2740–2743, OSCAR Pro 2742, original CARLOS 3083. Place on the print: `bcar1PrintCfgPg2_2012.txt` 101, `394, 249`, the same in all three. Text of the paper: the box at 394,242–251 is followed by “Medical complications eg. diabetes, hypertension, cardiac, pulmonary disease, obstructive sleep apnea”, under the heading “OBESITY (BMI > 30)” at 385,227.
* The 2007 paper has a box of its own (`bcar1PrintCfgPg2_2007.txt` 31).
* Source: The paper bcarRisk_2012.pdf and the caption of the screen.
* How it was checked: Position of the mark compared with the position of the words in the PDF.

### COR-112 · Medication history (`bpmh`): cross before “Patient was asked …”

* The cross is part of the drawing of the paper, not an answer: `bpmh_template_marked.pdf`, page 1, the same file in OSCAR 19 and OSCAR Pro (compared by checksum), used by `BpmhFormRetrieve.java` 55. The box on the page: `formBPMH.jsp` 324 in both. The table has no column for it, `oscarinit_bc.sql` 10–23 in both. In OSCAR 19 a check that asks for the tick is switched off as a comment, `BpmhFormBean.java` 86–94.
* Original CARLOS has a column for the answer (`otc_reviewed`, migration V1.0.59.58) and a real box on the paper, `PDFController.java` 306–321.
* Source: The paper states something that the program does not know.
* How it was checked: The paper of both programs was drawn as a picture and looked at; lines opened. The programs were not run. New behaviour: the package test “draws the tick only for an answer, and says when there is none”, run by us, passed (package commit 268a2ff). For an old list the paper says “(not recorded)”. The new paper was printed with made-up lists by its author.

### COR-47 · BC antenatal record 2007 and 2012: print of all pages together

* `props.getProperty("pg3_date1", "") == "" ? …` chooses the print without page 3: OSCAR 19 `formbcar2007pg1.jsp` 280 and 288, `pg2` 331 and 339, `pg3` 315 and 323, `formbcar2012pg3.jsp` 319 and 327; OSCAR Pro `formbcar2007pg3.jsp` 317 and 325; original CARLOS 397 and 406.
* Source: The stored answers of the page.
* How it was checked: Lines opened in all three for 2007 and in OSCAR 19 for 2012; not run.

### COR-85 · BC antenatal record 2020, page 1: number of cigarettes

* Screen: OSCAR 19 `formBCAR2020pg1.jsp` 1651 “# Cigarette per week” and 1732 “# Uses per day”; original CARLOS 2038 and 2142 with `oscarResources_en.properties` 8952; OSCAR Pro 1588 and 1669. The alcohol row (1587) says per week on both.
* Print: OSCAR 19 `BCAR2020_pg1.jrxml` 2789–2800 at x 500 and 550, y 504, and 2990–3001 at y 556; original CARLOS 2811–2822 and 3012–3023, same places. The words “Cigarettes per day” stand at y 504–513 of the paper.
* This row was a question in an earlier search. The unit of the print is clear by the rule: the form contradicts its own paper, naming the asked unit is the only right print of a saved number, and the number itself stays. It is the same kind of mistake as a weight printed with the wrong unit. The unit for new records stays a question.
* Source: The paper of the form itself, BCAR2020_pg1, section 9: “# Cigarettes per day”, “# Times used per (circle to specify) day week month”.
* How it was checked: Lines opened in all three; paper viewed as a picture and measured in the PDF.

### COR-120 · Counseling note, PDF: long notes

* `CounselingNotePrint.txt` 13 gives the note a field from 180 to 800, with 9 points for each line. The sheet is 792 high, and the lower frame of the paper `CounselingNoteForm.pdf` is at about 750. The program fills the field once and drops the rest: OSCAR 19 `FrmPDFServlet.java` 536–557, original CARLOS 652–680, OSCAR Pro 561–585. The print list and the paper are the same files in all three programs (compared by checksum).
* The column `comments` is of the type `text`, so a note can be much longer.
* Source: The saved note is longer than the printed one.
* How it was checked: Lines opened. The print was also made again outside the program, with made-up answers: the drawing lines of `FrmPDFServlet.java` with the original print list, the original paper and the PDF library of build 5040. The program itself was not run. Of 75 short lines, 63 stood above the frame, 5 on it or below it, and 7 were missing.
* The number of lines in the new print is calculated from the package (`reports.json`: height 559.58, 9 points, smallest size 6) and from the rule in `FittedText`, not printed. **For the reviewer:** 6 points are hard to read. A higher smallest size, for example 8, would use the additional page earlier.
* New behaviour: We looked at the paper of the new form, made by the print program of the state 13e1b5313cd with made-up answers: 75 lines stand on one page in smaller letters, all above the lower frame. Of 100 lines, 92 stand on the first page, then “More: see (a) on the added page”, and the added pages have the whole note.

### COR-152 · Printing answers that are not saved

* Letterhead: the page hides its buttons and prints itself, OSCAR 19 `formConsultant.jsp` 279–309, original CARLOS 329–365. Invoice: the page sends what is on the screen to the print program and saves nothing, OSCAR 19 `formInvoice.jsp` 78–90. Neither puts a word on the paper.
* Source: The paper and the record can disagree, and nothing says so.
* The mark today: on a page that the browser prints, a line above the form, “Not saved. This form is not in the chart.” or “Contains answers that are not saved.”; on a PDF, “UNSAVED ANSWERS”. A letter to another practice or an invoice for a payer should not leave with it, so the form asks first.
* This is different from both originals on purpose. It was decided on 22 December 2026 and holds for every form. It is no setting of a single form.
* How it was checked: Lines opened. New behaviour: engine commits f34409175a8 and aab353fbaab. Their author has browser tests for the question, for both answers and for the empty new form. We did not run them.
* A letter to somebody outside can also leave out the line with the name of the patient that the print puts on each page (engine commits b9113d025a9 and 7abadcca0f0). No form uses this yet.

### COR-159 · Two answers that exclude each other, on paper

* The original prints draw a mark for each stored answer and compare nothing. How such a record can come into being, and the lines of the pages: see “Two answers that exclude each other, addition” at the end of this page.
* Source: The form itself. Its page takes the first mark away when the second is set.
* How it was checked: Lines opened, not printed. New behaviour: engine commits 83dbfc3c3f4 (page) and fb9e157ee (PDF). The rule for the page is in the 223 tests that we ran in Node (see COR-07). For the PDF there is `PdfReportRendererUnitTest`. By the report of its author all 186 tests passed, among them `shouldPrintBothMarks_ofAChoiceThatExcludesOne`, which fails without the change. We did not run them.

### COR-151 · Annual exam: “Print Page” of the women's review

* The button opens a page of its own with the number of the saved record, OSCAR 19 `formannualfemale.jsp` 266, OSCAR Pro 267, original CARLOS 276. This page reads the record from the database, `formannualfemaleprint.jsp` OSCAR 19 and OSCAR Pro 60–66, original CARLOS 73–77. The men's review and `annual-v2` have no such button.
* Source: The screen: the button stands on it and prints something else.
* How it was checked: Lines opened, not run. New form: the button prints the answers on the screen (package `annual`, `behaviour.json` and `reports.json`, read).

### COR-48 · BC antenatal record 2012, page 2: follow-up of the Edinburgh depression scale

* Screen: OSCAR 19 `formbcar2012pg2.jsp` 1486–1493. Print: `bcar2PrintCfgPg1_2012.txt` 75 and `bcar2PrintCfgPg2_2012.txt` 75 have only ar2_labEdinY, the same in all three. Paper: box at 312,217–224 “Yes”, box at 338,217–224 “No”. 2007: `bcar2PrintCfgPg1_2007.txt` 62–63.
* Source: The paper bcar2_2012.pdf; the 2007 edition prints both answers.
* How it was checked: Print maps searched in all three; boxes measured in the PDF.

### COR-119 · BC labour and birth summary 2008: number of prostaglandin inserts

* The list of the print has a blank behind the last comma, `bclb2008PrintCfgPg1.txt` 44 (`labNumInserted … 8 , `). So the program takes the blank as the text to print instead of the answer: OSCAR 19 `FrmPDFServlet.java` 603–608, original CARLOS 736, OSCAR Pro 636. The box of the page: OSCAR 19 `formbcbirthsummo2008.jsp` 753. The print list and the paper are the same files in all three programs (compared by checksum).
* Source: The paper has a line “Inserted ____” for it.
* How it was checked: Lines opened. The print was also made again outside the program, with made-up answers: the drawing lines of `FrmPDFServlet.java` with the original print list, the original paper and the PDF library of build 5040. The 2 was not on the paper, and the cross for prostaglandin was. Later a second reviewer ran OSCAR 19 and original CARLOS with an answer in every box: the number is in both rows and on no paper.

### COR-172 · BC labour and birth summary 2008: “Nurses present”

* The line of the print list has a blank behind its last comma, `bclb2008PrintCfgPg1.txt` 248 (`birNurPres … 8 , `), in all three programs. The program takes the blank as the text to print, as in COR-119. These two lines are the only ones of this kind in the print lists of all forms, as a second reviewer counted.
* Source: The paper has a box “Nurses present”, and the boxes above and below it are printed.
* How it was checked: a second reviewer filled every box of the form in OSCAR 19 (Stable 2026 build 5040) and in original CARLOS (d09ece3da) and printed it twice. We read the rows and the text of the PDF files: the names are stored, and they are on none of the four papers; “MD/RMs present” is on all of them.
* New behaviour: the package has the box in its print (`reports.json`). Read, not run.
* The package test `several-lines.test.js` (package commit 865ec73) asks that the paper gets all names, with room for three lines. We ran it, and it passed.

### COR-49 · BC labour and birth summary 2008: induction, “Other” and “Primary indication”

* `bclb2008PrintCfgPg1.txt` 46 and 47: both `355, 160`, the same in all three. 2003: `bclbPrintCfgPg1.txt` 39–40, 323 and 423. On the paper “Other:” ends at about 355 and “Primary Indication:” runs from about 384 to 452.
* Source: The paper bcbirthsummary2008.pdf has the caption “Primary Indication:”; the 2003 edition prints the two apart.
* How it was checked: Print maps compared in all three; the paper looked at.

### COR-50 · Mental health referral, assessment and outcome (`mental-health`)

* Comparison of the field names of `formmhreferral.jsp`, `formmhassessment.jsp` and `formmhoutcome.jsp` with their print pages: these 18 are missing in all three systems. In OSCAR Pro the phone number is also missing on the referral print.
* Source: The screen pages of the same form.
* How it was checked: Compared by script in all three; not run.
* Numbers on paper: the print page takes the line of the list with this number, OSCAR 19 `formmhreferralprint.jsp` 150–152, original CARLOS 173–179. The list has 50 places, and those after the last line are “null” (`EctFileUtil.java` 39–60). The two equal lines are 30 and 31 of `mhReferral/PsychosocialIssues.txt`; see also Q-42. New paper: read in the package, and run by a second reviewer.

### COR-51 · BC antenatal record 2012, page 1: topic “Maternity pathway”

* Screen “Maternity pathway”: OSCAR 19 `formbcar2012pg1.jsp` 2453–2454, OSCAR Pro 2455, original CARLOS 2783. Print: `bcar1PrintCfgPg1_2012.txt` 115, `487, 631`, the same in all three. Paper: the box at 487,625–632 is followed by “Breastfeeding”. The 2007 paper has “Maternity pathway” (`bcar1PrintCfgPg1_2007.txt` 254).
* Source: The paper bcar1_2012.pdf and the caption of the screen.
* How it was checked: Position of the mark compared with the position of the words in the PDF.

### COR-52 · Growth charts and fundal height: two measurements at the same place

* `prop.setProperty(xy[0], xy[1])` keeps one value for each horizontal position: original CARLOS `FrmPdfGraphicGrowthChart.java` 72, OSCAR 19 and OSCAR Pro 49.
* The fundal height of the antenatal records has the same fault: `FrmPdfGraphicAR.java`, original CARLOS 106, OSCAR 19 and OSCAR Pro 82. The position is counted in days, so two heights of one day have the same one.
* Source: The table on the same page.
* How it was checked: Lines opened in all three; not run.

### COR-117 · BC antenatal record 2003, 2007 and 2012: fundal height outside the chart

* `if (xNum < fStartX || xNum > fEndX || yNum < fStartY || yNum > fEndY) return;`: OSCAR 19 and OSCAR Pro `FrmPdfGraphicAR.java` 74, original CARLOS 98. The range is weeks 16 to 40 and 11 to 40 cm in `bcar2PrintGraphCfgPg1.txt`, `…Pg2.txt`, `…Pg1_2007.txt` and `…Pg1_2012.txt`.
* Source: The table of the visits on the same paper has the height.
* How it was checked: Lines opened in all three; not run.
* New behaviour: We looked at the paper of the new form, made by the print program of the state 13e1b5313cd with made-up answers: in the editions 2007 and 2012 a height of 38 cm in week 41 has the sign † in the chart, and the added page says “Weeks 41, Height in cm 38”. The height of week 30 is in the chart. The edition 2003 was not looked at.

### COR-116 · BC newborn record 2008: city

* `c_city` is a box on all three pages (OSCAR 19 `formBCNewBorn2008pg1.jsp` 572, page 2 532, page 3 536), but no print list names it: `bcNB2008PrintCfgPg1.txt` 246–248, `…Pg2.txt` 183–185, `…Pg3.txt` 158–160 have the address, the province and the postal code. The print list and the paper are the same files in all three programs (compared by checksum).
* Source: The page asks for it. The print of the earlier edition has the city (`bcnb1PrintCfgPg1.txt` 23). The differences register has this as N06.
* How it was checked: Lines opened. The print was also made again outside the program, with made-up answers: the drawing lines of `FrmPDFServlet.java` with the original print list, the original paper and the PDF library of build 5040. The program itself was not run. The city was not on the paper.

### COR-115 · BC newborn record, edition before 2008: “Deferred”

* `ar2_9Test1a` stands twice in the list, first with a cross and then with the word DEFERRED (`bcnb2PrintCfgPg1.txt` and `…Pg2.txt` 10–11). The second entry replaces the first. The box and its caption are only notes attached to the paper `bcnewborn2.pdf`, and the program does not copy such notes. The print list and the paper are the same files in all three programs (compared by checksum).
* Source: The paper as it was drawn has a box. The differences register has this as N07.
* How it was checked: Lines opened. The print was also made again outside the program, with made-up answers: the drawing lines of `FrmPDFServlet.java` with the original print list, the original paper and the PDF library of build 5040. The program itself was not run. The paper had the word and no box.
* New behaviour: We looked at the paper of the new form, made by the print program of the state 13e1b5313cd with made-up answers: the box and its caption are there, with a cross when the test was deferred.

### COR-53 · Growth chart 0 to 36 months, boys, head circumference: gestational age at birth

* OSCAR 19 `growthBoyHead0_36Print.txt` 5 is switched off with `#`; `growthGirlHead0_36Print.txt` 5 prints at 360,656. Original CARLOS the same, one line lower. The words “GESTATIONAL AGE AT BIRTH … WEEKS” stand at 657 (boys) and 660 (girls).
* OSCAR Pro is not affected: it uses another chart without this line. The finding had named OSCAR Pro too.
* Source: The paper itself and the girls' sheet.
* How it was checked: Files opened in all three, text positions measured, the sheet of OSCAR Pro looked at.

### COR-54 · Lab requisition 2010: address of another letterhead

* OSCAR 19 `formlabreq10.jsp` 385 (joined) and 390 (with a space), OSCAR Pro 461 and 484, original CARLOS 382 and 387. The checker of an earlier search had said that OSCAR Pro is right; it has the same line.
* Source: The next lines of the same script show it with a space.
* How it was checked: Lines opened in all three.

### COR-124 · Annual exam and mental health: later pages without a name

* Women's review: the print page begins a new page by itself (`page-break-before: always`), OSCAR 19 and OSCAR Pro `formannualfemaleprint.jsp` 491, original CARLOS 550. The name is written once, 109 and 122.
* Mental health: the name is written once at the top, and there is no heading that is repeated: OSCAR 19 `formmhassessmentprint.jsp` 107, `formmhoutcomeprint.jsp` 106, `formmhreferralprint.jsp` 107; OSCAR Pro 109, 108, 109; original CARLOS 119, 117, 123.
* Source: A clinical page without a name cannot be assigned to a patient. The BC newborn record, for example, has the name on each of its pages.
* How it was checked: Lines opened in all three; not printed. The new line on each page is by the report of the author of the print program.

### COR-94 · All forms: confidentiality statement and page numbers on paper

* Pages printed from the browser. A filter adds the statement at the end of a page. In original CARLOS, `web.xml`, it is mapped at 362–365, after `struts2-execute` at 337–343. Struts answers the request of every form page itself, so the filter behind it is never reached; two comments in the same file say this of such filters, 177 and 283. In OSCAR 19 the filter is mapped to `*.jsp`, `*.do`, `*.html` and `*.htm`, `web.xml` 79–97, and form pages have such addresses there.
* PDFs. `FrmPDFServlet` makes the PDFs of most forms. In original CARLOS it takes a plain writer, `PdfWriter.getInstance`, 349. OSCAR 19 (238) and OSCAR Pro (254) take `PdfWriterFactory.newInstance`, which writes the statement and “Page n of m” on every page. Original CARLOS still has this factory and uses it for other PDFs, for example the chart print and the laboratory results.
* Source: The setting itself says “added to all printed materials (PDFs, page printouts, etc)”, original CARLOS `carlos.properties` 25.
* Further than OSCAR 19: the correction is meant for every paper copy. The PDFs of the BC antenatal record 2020 (`bc-ar-2020`), the medication history (`bpmh`) and the Rourke record 2017 are made by other programs. By the source they have no clinic statement in OSCAR 19 either. The Rourke record 2020 does not exist in OSCAR 19. OSCAR Pro has it, also without a statement.
* How it was checked, pages: Five addresses of the running original CARLOS were read with a signed-in session. Two fixed pages had the statement and the words that mark the end of the print. ALPHA, the falls history and a page of the provider's schedule had neither. For OSCAR 19 this half was only read in the source.
* How it was checked, PDFs: The PDF of the laboratory requisition, oldest edition, was printed from both programs and laid side by side. OSCAR 19 has “Page 1 of 1” and “Personal Health Information: CONFIDENTIAL” at the foot; original CARLOS has nothing there. **Only this PDF was seen.** For the others the source was read: they use the same program.
* New behaviour: engine commits 6acfc813a3d (page printed from the browser) and 74cf27fe989 (PDF), both in this pull request. The maker of the print program ran it over the 26 packages with a print file, with an empty and a full record, with a long statement of three sentences and with a short one (state 13e1b5313cd, which is not in the pull request yet). We read the log of this run and looked at PDFs of four forms: every sheet had its number and the day of printing. The print from the browser was not looked at.
* Decided for the building: the statement is broken into lines. OSCAR 19 writes it in one line. The statement that CARLOS is delivered with has 531 characters. In the 6 point type of the footer it is about 1,380 points long, and a Letter page is 612 points wide, so in one line more than half of it would be lost. CARLOS already breaks it for laboratory results, `LabPDFCreator.java` 200, but there the page leaves room for the footer.
* Sheets without room for the long statement, with the free height at the foot. The number of the page and the date are on all of them. With the short statement none is missing.

| Form | Sheets | Free height in points |
| --- | --- | --- |
| `bc-ar-2012` | 1, 2 and 3 | 8, 8 and less |
| `bc-ar-2020` | 1 to 5 | 7 |
| `bc-labourbirth` | 1 | 7.5 |
| `bc-newborn` | 2 and 3 | 22, but too narrow beside the printed text |
| `health-passport` | 1 | 9 |
| `lab-req-2007`, `lab-req-2010` | 1 | 15.5 |
| `mental-health-form1` | 1 to 3 | 15.5 |
| `mental-health-form14` | 1 | 15.5 |
| `mental-health-form42` | 1 and 2 | 15.5 |

* The date of printing stands in the line of the page number, for example “Page 1 of 2 · printed …”. OSCAR 19 has this date in a third line, together with a text of the product (“Created by …”). The text of the product does not come back.

### COR-55 · Heart failure (`chf`): creatinine

* OSCAR 19 `formchf.jsp` 989, 994 and 999 (“mmol/L”) against 983 (“umol/L”); original CARLOS 1022, 1028 and 1034 against 1016; OSCAR Pro 990, 995 and 1000 against 984.
* Input check: OSCAR 19 987, 992 and 997 call `checkIt` with the pattern of two or three digits and calculate only when it matches; `checkIt` (373–385) shows a message and returns false, but does not clear the box or stop saving.
* Source: The form itself: heading “male <114 female <90 umol/L” and the division by 88.4 in the formula, which fits µmol/L only.
* How it was checked: Lines opened in all three; the pattern tried in node with 0.09, .09, 9, 90 and 900.

### COR-56 · INR record BC (`bc-inr`): colours of the warfarin tablets

* OSCAR 19 `formbcinr.jsp` 491, original CARLOS 504, OSCAR Pro 493.
* Source: [TARO-WARFARIN product monograph, Health Canada](https://pdf.hres.ca/dpd_pm/00084195.PDF): “7.5 mg: Yellow”, 5 mg peach, 6 mg teal, 10 mg white.
* Source: [COUMADIN product monograph, Health Canada](https://pdf.hres.ca/dpd_pm/00038460.PDF): no 7 mg tablet.
* How it was checked: Lines opened; both monographs downloaded and searched.

### COR-57 · Perimenopausal (`perimenopausal`): vitamin D

* OSCAR 19 `formperimenopausal.jsp` 868 against 1027–1030; original CARLOS 892; OSCAR Pro 869. 1 µg is 40 IU, so 400 mg = 400 000 µg = 16 000 000 IU.
* Source: The form itself: “200 IU/day” and “400 - 800 IU/day” under Vitamin D.
* How it was checked: Lines opened, number recalculated.

### COR-58 · BC antenatal record 2020, page 2: rubella and HIV

* Original CARLOS `formBCAR2020pg2.jsp` 411–418 (Imm = “yes”, NonImm = “no”) and 442–449 (Neg = “no”, Pos = “yes”). OSCAR 19 371–376 and 397–402, OSCAR Pro 307–312 and 333–338. Paper text: “Rubella Imm Non-imm”, “HIV Neg Pos”.
* An earlier search said that “Yes” meant negative for HIV. That is wrong: “Yes” is on the Pos column.
* Source: The paper BCAR2020_pg2; OSCAR 19 and OSCAR Pro.
* How it was checked: Lines opened in all three; text of the paper read.

### COR-175 · “Synchronize” on three BC forms

* The word stands inside a Java text on the page, `<%= … "<fmt:message key='…synchronize'/>" … %>`. Such a tag is not carried out there, so the page has a link without a word. Original CARLOS `formbcbirthsummo2008.jsp` 685, `formBCNewBorn2008pg3.jsp` 569 and `formbcar2007pg2.jsp` 1821. OSCAR 19 has the word at the same place (639, 515 and 1526), OSCAR Pro too (641, 517 and 1528).
* When it appears: the last name, first name, address, city, province, postal code or telephone number of the chart is not the one of the record (`formbcbirthsummo2008.jsp` 82–92). A click copies these details and the health number into the page (263–272).
* The other pages of the two other forms show the word: newborn 2008 pages 1 (623) and 2 (566), antenatal 2007 pages 1 (1154) and 3 (1680).
* We searched all pages of original CARLOS for the same construction. The other places are those of COR-176, and `rx/Preview2.jsp`, where the text is not used.
* Source: OSCAR 19 and OSCAR Pro, and the other pages of the same forms in CARLOS.
* How it was checked: a second reviewer opened the forms with made-up patients. We counted the word on the captured pages. Birth summary 2008: in 7 pages of OSCAR 19 (Stable 2026 build 5040), in none of original CARLOS (d09ece3da). Newborn 2008, page 3: in 11 of 13 pages of OSCAR 19, in none of 13 of CARLOS; on pages 1 and 2 in 11 of 13 of both. Antenatal 2007, page 2: original CARLOS, opened again with an address that by their report differs from the chart, has no such word.
* New behaviour: the packages have the link with its word on every page of the three forms. The window with the two values was read in the engine, not run.

### COR-59 · BC labour and birth summary, both editions: estimated blood loss

* OSCAR 19 `formbcbirthsummo.jsp` 1176 and `formbcbirthsummo2008.jsp` 1163; original CARLOS 1288 and 1384; OSCAR Pro 1178 and 1165. Print places 477,409 and 455,449 are the middle boxes.
* Source: Both paper forms: “500 - 1000 cc” and “500-1000ml”.
* How it was checked: Lines opened; both papers looked at.

### COR-60 · BC labour and birth summary 2008: cord clamped

* OSCAR 19 `formbcbirthsummo2008.jsp` 1083–1084 and OSCAR Pro 1085–1086 (closing bracket missing), original CARLOS `oscarResources_en.properties` 12803.
* Source: The paper bcbirthsummary2008.pdf: “Late (≥2min)”.
* Languages: French, Spanish, Polish and Portuguese had the same mistake (`oscarResources_fr.properties` 13339, es 12670, pl 12605, pt_BR 12870). There the corrected words are in English.
* How it was checked: Lines opened; the paper looked at.

### COR-132 · Medication history (`bpmh`): the two dates at the top

* OSCAR 19 `BpmhFormBean.java` 59 and OSCAR Pro 57: `new SimpleDateFormat("MM-dd-yyyy")`. The labels: `oscarResources_en.properties` 8375 and 8376 in OSCAR 19. The page: `formBPMH.jsp` 131–137 in both. The paper takes the same text, field `formDateFormatted` of `bpmh_template_marked.pdf`.
* “Printed on” shows the stored day of the last change, `BpmhFormHandler.java` 210. It is set when the list is saved, `BpmhFormRetrieve.java` 93. A later print does not change it.
* Original CARLOS has both right: `BpmhForm2Bean.java` 60 and the label “Last saved on (dd/mm/yyyy)”. The new form does the same.
* Source: The label of the form itself, and the corrected program of original CARLOS.
* How it was checked: Lines opened in all three. The fields of the paper were read from the file. Not run.

### COR-130 · Medication history (`bpmh`): label of the date of birth

* The label is `colcamex.formBPMH.patient.dob`: `oscarResources_en.properties` 8384 in OSCAR 19, 8943 in OSCAR Pro, 11207 in original CARLOS. The date: `Demographic.java` 1120–1122, year first, on the page (OSCAR 19 and OSCAR Pro `formBPMH.jsp` 165–167, original CARLOS 269–271) and on the paper.
* Source: The paper says “Date of Birth:” without a note.
* Languages: French, Spanish, Polish and Portuguese had the same note. It is taken away there too. The words before it stay, so nothing had to be translated.
* How it was checked: Lines opened; text and fields of the paper read. The new labels were read in the five language files of the form.

### COR-61 · Lab requisition, oldest edition (`lab-req`): white blood cell count

* OSCAR 19 `formlabreq.jsp` 674 and `formlabreqprint.jsp` 431; original CARLOS 691 and 448; OSCAR Pro 676 and 427. Insurer: OSCAR 19 386.
* Source: The paper newReqLab.pdf: “W. B. C. count”.
* How it was checked: Lines opened; text of the paper read.

### COR-62 · BC antenatal record 2007 and 2012, pages 2 and 3: three-hour glucose test

* OSCAR 19 `formbcar2007pg2.jsp` 1384, `pg3` 1252, `formbcar2012pg2.jsp` 1402, `pg3` 1266; original CARLOS 1637 (text key), 1496, 1701, 1557; OSCAR Pro 1386, 1254, 1404, 1268. 2020 edition: original CARLOS `oscarResources_en.properties` 8882.
* Source: The 2020 edition of the same record says “GTT”.
* Source: [MedlinePlus, Gamma-glutamyl transferase (GGT) test](https://medlineplus.gov/lab-tests/gamma-glutamyl-transferase-ggt-test/): “The GGT enzyme is found throughout your body, but it is mainly found in your liver.”
* Source: [PMC2453676](https://pmc.ncbi.nlm.nih.gov/articles/PMC2453676/): the 3-hour oral glucose tolerance test before birth.
* How it was checked: Lines opened; both web pages read.

### COR-63 · Annual exam V2 (`annual-v2`), both sexes: risk factors for osteoporosis

* OSCAR 19 `formannualfemaleV2.jsp` 1189, `formannualmaleV2.jsp` 1143; OSCAR Pro 1190 and 1144; original CARLOS 1240 (`oscarResources_en.properties` 11861) and 1205.
* Source: [Osteoporosis in menopause, table 11.3](https://pmc.ncbi.nlm.nih.gov/articles/PMC5110318/): major “Primary hyperparathyroidism”, minor “Past history of clinical hyperthyroidism”.
* Languages: the French, Polish and Portuguese message files of original CARLOS name the thyroid disease too, for example “Hyperthyroïdie primitive” (`oscarResources_fr.properties` 11979, pl 10583, pt_BR 10844). Nobody translates anything new for these forms, so the corrected words are in English there: corrected, not translated. The Spanish file has only the English words.
* How it was checked: Lines opened; the table read.

### COR-64 · Perimenopausal: definition of osteoporosis

* OSCAR 19 `formperimenopausal.jsp` 999–1002 and 1010; original CARLOS 1031–1032 and 1044; OSCAR Pro 1000–1001 and 1011.
* Source: [2002 clinical practice guidelines for osteoporosis in Canada](https://pmc.ncbi.nlm.nih.gov/articles/PMC134653/): “Osteoporosis is defined as a T-score lower than –2.5.”
* How it was checked: Lines opened; guideline page read.

### COR-65 · HOME FAST (`home-fast`), item 3: slippery floors

* OSCAR 19 `formhomefalls.jsp` 241 and 281–283; OSCAR Pro 242 and 282–284; original CARLOS `oscarResources_en.properties` 3808 and 3810.
* Source: [HOME FAST, revised 2012](https://stopfallsathome.com.au/wp-content/uploads/2019/06/HOME-FALLS-AND-ACCIDENTS-SCREENING-TOOL-revised-2012.pdf), items 1 and 3.
* How it was checked: Lines opened; the published tool downloaded and read.
* Languages: French, Spanish, Polish and Portuguese have a shorter sentence of their own in original CARLOS, without this mistake (`oscarResources_fr.properties` 13027, es 9521, pl 12293, pt_BR 12558). It stays as it is; it leaves out the floors of the other rooms. Only the English sentence is corrected.

### COR-66 · Antenatal psychosocial assessment (`alpha`): two repeated captions

* One text key is used twice: OSCAR 19 `formalpha.jsp` 156 and 271, and 180 and 401; original CARLOS 157 and 243, and 176 and 348; OSCAR Pro 157 and 272, and 181 and 402. Older pages: OSCAR 19 `provider/formALPHA.jsp` 290 and 416, `provider/formALPHAprint1.jsp` 89 and 189; original CARLOS `provider/formALPHAprint1.jsp` 99 and 199.
* Languages: Portuguese had the same mistake as English. The two corrected captions are in English there: corrected, not translated. French, Spanish and Polish have the opposite mistake, see COR-96.
* Source: The form's own older pages: “What was your parents' relationship like?” and “Prenatal education services”. The published ALPHA guide could not be opened.
* How it was checked: Lines opened.

### COR-96 · Antenatal psychosocial assessment (`alpha`) in French, Spanish and Polish: two captions of the risks

* The same two text keys as in COR-66, used in two places each: OSCAR 19 `formalpha.jsp` 156 and 271 (relationship), 180 and 401 (prenatal education); original CARLOS 157 and 243, 176 and 348. In English and Portuguese the words fit the first place, and COR-66 corrects the second. In French, Spanish and Polish they fit the second place: “Comment était la relation entre vos parents?” and “Services d'éducation prénatale”.
* The Spanish and Polish files name each key twice, and the program uses the last one. The words for the first place are there, but they never appear. Spanish: OSCAR 19 2917 and 2946, 2922 and 2978; original CARLOS 3628 and 3657, 3633 and 3689. Polish: OSCAR 19 2463 and 2492, 2468 and 2524; original CARLOS 3166 and 3195, 3171 and 3227. The French file has each key once: OSCAR 19 3527 and 3532, original CARLOS 3159 and 3164.
* Source: The form contradicts itself. The question about the parents stands under the heading “La relation de couple”.
* Words for the correction that need no new translation: the older print page of the same form in original CARLOS has both captions in all three languages, `provider.formALPHAprint.coupleRelationship.q1` and `provider.formALPHAprint.prenatalEducation`. French 2604 and 2609: “Comment décririez-vous votre relation avec votre partenaire ?” and “Éducation prénatale (refus ou abandon)”. Spanish 3066 and 3071, Polish 2605 and 2610.
* How it was checked: Lines opened in the message files of the three programs. The pages were not run in these languages. Nobody who speaks them has read the words for this page.
* New behaviour: package commit 1080447. The four tests “COR-96” in `alpha.test.js` passed when we ran them in Node: new visits in French, Spanish and Polish, visits that were saved before, and no change in English and Portuguese.

### COR-170 · Antenatal psychosocial assessment (`alpha`) in Portuguese: question about self-esteem

* The text `formAlpha.msgSelfEsteemConcerns` is “Auto-estima (CA, WA)”: OSCAR 19 `oscarResources_pt_BR.properties` 3563, original CARLOS 4166. OSCAR Pro has the English question there (2385). The other languages have the question.
* Words for the correction that need no new translation: `provider.formALPHAprint.selfEsteem.q1` of the older print page, original CARLOS 3596: “Quais preocupações você tem sobre tornar-se/ser mãe?”.
* Source: The form in its other languages.
* How it was checked: Lines opened, the page was not run in Portuguese. Nobody who speaks it has read the words for this page. New behaviour: package commit 615de30, not published yet; the test “COR-170” in `alpha.test.js`: run by us in Node, passed.

### COR-67 · WorkSafeBC report (`bc-wcb`): estimated time off work

* OSCAR 19 `billing/CA/BC/formwcb.jsp` 710–711, original CARLOS 762, OSCAR Pro 720. Correction page: OSCAR 19 `billingTeleplanCorrectionWCB.jsp` 565–567.
* Source: [WorkSafeBC, Physician's Report, form 8/11](https://bccfe.ca/wp-content/uploads/2020/07/8_11-pdf-en.pdf): “14–20 days”, “> 20 days”.
* Source: The software's own page for correcting a claim shows code 9 as “> 20 days”.
* How it was checked: Lines opened; the official form downloaded and read.

### COR-68 · Mental Health Act Form 14 (`mental-health-form14`): title

* OSCAR 19 `formMentalHealthForm14.jsp` 333–335, original CARLOS 347–349, OSCAR Pro 334–336. The text below the heading is the consent (OSCAR 19 340–372).
* Source: The paper mentalHealthForm14.pdf.
* How it was checked: Lines opened; text of the paper read.

### COR-69 · MMSE (`mmse`): the sentence to repeat and the drawing

* OSCAR 19 `formmmse.jsp` 243 and 381–382, original CARLOS 262 and 409, OSCAR Pro 244 and 383.
* Source: [Mini-Mental State Examination, University of Toronto](https://meded.temertymedicine.utoronto.ca/sites/default/files/assets/resource/document/mini-mental-state-examinationmmse.pdf): “No ifs, ands, or buts.” and “Ignore tremor and rotation.”
* How it was checked: Lines opened; the published sheet downloaded and read.

### COR-70 · CES-D (`cesd`): scoring note

* OSCAR 19 `formCESD.jsp` 607–609, original CARLOS 634–635, OSCAR Pro 608–609. The calculation gives the four positive items 3, 2, 1, 0: OSCAR 19 118–145.
* Source: [CES-D](https://saferbirth.org/wp-content/uploads/cesdscale.pdf): “The scoring of positive items is reversed.”
* How it was checked: Lines opened; the published scale downloaded and read.

### COR-71 · Annual exam V2, both sexes: two notes on osteoporosis

* OSCAR 19 `formannualfemaleV2.jsp` 1161 and 1248, `formannualmaleV2.jsp` 1115 and 1199; OSCAR Pro 1162, 1249, 1116 and 1200; original CARLOS `oscarResources_en.properties` 11854, female 1299, male 1176 and 1261.
* Languages: the French, Polish and Portuguese message files of original CARLOS translate the wrong “yes”, for example “65 ans oui ou 1 FR majeur” (`oscarResources_fr.properties` 11971, pl 10575, pt_BR 10836). The whole note is in English there now: corrected, not translated.
* Source: Other lines of the same pages, for example “annual FOB age 50 yrs”.
* How it was checked: Lines opened.

### COR-127 · BC antenatal record 2007 and 2012: words of the Edinburgh scale

* OSCAR 19 `formbcar2007pg2.jsp` 2501, 2583 and 2643, `formbcar2012pg2.jsp` 2741, 2823 and 2883; OSCAR Pro two lines further down. The tenth question has “occured” there (2649, 2889). Original CARLOS has the published words, `oscarResources_en.properties` 12292, 12308, 12302 and 12290.
* The scoring guide that all three programs print (`EPDS_TWEAK.pdf`, the same file) says “Not quite so much now” and “No, never”. At question 6 it has the words of OSCAR 19, without “at all”. That paper stays as it is.
* Languages: the French words of original CARLOS stay. Spanish, Polish and Portuguese have the English words there.
* Source: [the scale as published in 1987, sheet of New Jersey](https://nj.gov/health/fhs/maternalchild/documents/PPD-Edinburgh-Scale.pdf): “Not quite so much now”, “Yes, most of the time I haven’t been able to cope at all”, “No, never”, “occurred to me”.
* How it was checked: Lines opened in all three, and the published sheet and the printed guide were read. The points of the answers are the same in all of them.

### COR-72 · BC labour and birth summary 2008: fetal position at delivery

* Original CARLOS `formbcbirthsummo2008.jsp` 1027–1033 with `oscarResources_en.properties` 11937; OSCAR 19 922–925; OSCAR Pro 927.
* Source: The paper bcbirthsummary2008.pdf: “Fetal Position at Delivery: OA OP Other:”.
* Languages: French, Polish and Portuguese had the same mistake (`oscarResources_fr.properties` 12075, pl 10679, pt_BR 10940). There the corrected word is in English.
* How it was checked: Lines opened; the paper looked at.

### COR-143 · WorkSafeBC report: title

* `formwcb.jsp`: OSCAR 19 444–445, OSCAR Pro 454, original CARLOS 479–480.
* Source: The name of the program that shows the form.
* How it was checked: Lines opened. New behaviour: package commit 656e412, test “COR-143: has the title of the report and never the name of the old program”. The builder ran it with the other tests of the two forms in a browser, with a stand-in for the server: 58 of 58 passed. It was not run with a server or a database, and the two forms are not in a delivered version yet.

### COR-133 · BC antenatal record 2020: three narrow date boxes

* In the originals the boxes have the size 8 and hold a date of ten characters: `d_medicalHistoryImmunizationsTDAPDate`, `d_substanceQuitCannabisDate` and `d_investigationsGBSDate`. OSCAR 19 `formBCAR2020pg1.jsp` 1485 and 1781, `formBCAR2020pg2.jsp` 616; OSCAR Pro 1419–1422, 1718 and 552; original CARLOS 1826–1830, 2205–2209 and 707–709. The box takes more characters than it shows, so nothing is lost.
* Source: The date itself.
* How it was checked: Lines opened in all three. The builder measured the new page in a browser before the correction: the date needs 67 pixels, and the box showed 60. The boxes have the size 10 now, and by the builder a browser test finds the whole date in them. The original pages were not measured.
* The boxes for an earlier pregnancy in the editions 2003, 2007 and 2012 are narrow too (size 6). They are meant for month and year, which fits, and stay as they are.

### COR-73 · Growth charts 2 to 19 years (`growth-charts`): heading

* OSCAR 19 `formGrowthChart.jsp` 354, original CARLOS 370, OSCAR Pro 356. `__fEndX : 19` in all six graph maps.
* Source: The sheets: “2 TO 19 YEARS”.
* How it was checked: Lines opened; text of the sheets and the graph maps read.

### COR-74 · BC antenatal record, editions before 2020: preferred language

* OSCAR 19 `formbcarpg1.jsp` 410, `formbcar2007pg1.jsp` 564, `formbcar2012pg1.jsp` 572; original CARLOS 466, 660 and 742; OSCAR Pro 412, 566 and 574. 2020 edition: OSCAR 19 `formBCAR2020pg1.jsp` 346 “Hindi”.
* Source: The 2020 edition of the same record.
* How it was checked: Lines opened in all three.

### COR-176 · “VIEW PAGE:”

* Missing: the cause is the one of COR-175, original CARLOS `formbcar2007pg2.jsp` 1165. The page is opened for reading by “View: AR2 (pg.1)” on page 1. In the BC newborn record before 2008 the notice is missing too (pages 1 to 3: 470, 503 and 500), but the links to a page for reading are switched off there, in OSCAR 19 as well.
* Shown always: original CARLOS writes the words without asking whether the page is open for reading: `formbcbirthsummo.jsp` 537, `formchppg1.jsp` 553, `formchppg2.jsp` 530 and `formimmunallergy.jsp` 338. OSCAR 19 asks first: 505, 520, 498 and 331.
* Source: OSCAR 19, and the word itself.
* How it was checked: Lines opened. On new forms that a second reviewer opened with made-up patients the words are there in original CARLOS (d09ece3da), in all three forms, and in OSCAR 19 (Stable 2026 build 5040) in none. The page 2 of 2007 was read, not run.
* New behaviour: read in the packages. The reading windows of the three antenatal records have no such text yet.

### COR-75 · Mental Health Act Form 1 and Form 42, on the screen

* Form 1: OSCAR 19 415, 477, 507, 510, 667; original CARLOS 445, 511, 546, 551, 740; OSCAR Pro 416, 478, 508, 511, 668. Form 42: OSCAR 19 453, 500, 552; original CARLOS 478, 531, 590; OSCAR Pro 454, 501, 553.
* Source: The printed forms have the right words.
* How it was checked: Lines opened or found by search in all three.

### COR-76 · Self-efficacy

* OSCAR 19 561, 885, 1335, 1492, 1538, 1553; original CARLOS 580, 927, 1418, 1593, 1648, 1666; OSCAR Pro 562, 886, 1336, 1493, 1539, 1554. The form's own line 1553 says “sad or down in the dumps”.
* Source: Only one reading is possible.
* How it was checked: Lines opened or found by search in all three.

### COR-77 · CES-D (`cesd`)

* OSCAR 19 212, 227 and 463; original CARLOS 222, 238 and 484; OSCAR Pro 213, 228 and 464.
* Source: [CES-D](https://saferbirth.org/wp-content/uploads/cesdscale.pdf): “Please tell me how often you have felt this way during the past week.”
* How it was checked: Lines opened or found by search in all three.

### COR-78 · Mental health referral and assessment (`mental-health`): lists and print

* Lists `PsychiatricSymptoms.txt` 4 and 22, `PsychosocialIssues.txt` 13 (each in mhReferral and mhAssessment), `mhAssessment/TreatmentPlan.txt` 2 and 3, `mhReferral/InterventionsRequested.txt` 10, the same in all three. Print label: OSCAR 19 `formmhoutcomeprint.jsp` 155, OSCAR Pro 157; right in original CARLOS. The record stores the position in the list, not the word: the print reads line “stored number minus 1”, `formmhoutcomeprint.jsp` 140–175.
* Source: Only one reading is possible.
* How it was checked: Lists searched in all three; the reading of the position checked in the print page.

### COR-79 · Annual exam V2 (`annual-v2`)

* OSCAR 19 `formannualfemaleV2.jsp` 1229, `formannualmaleV2.jsp` 1180 and 1302; original CARLOS male 1242 and 1367, `oscarResources_en.properties` 11873; OSCAR Pro 1230, 1181 and 1303.
* Source: Only one reading is possible.
* Languages: the French, Polish and Portuguese words for caffeine are right and stay.
* How it was checked: Lines opened or found by search in all three.

### COR-80 · Perimenopausal (`perimenopausal`): name of the journal, twice

* OSCAR 19 1013 and 1044, original CARLOS 1048 and 1080, OSCAR Pro 1014 and 1045. The two articles were not opened.
* Source: Only one reading is possible.
* How it was checked: Lines opened or found by search in all three.

### COR-181 · BC newborn records: misprints

* Edition before 2008: OSCAR 19 `formbcnewbornpg1.jsp` 1015 (descibe), 1025 (umblical), 1070 (MEG.) and 1214–1215 (FROM BY EXAM), OSCAR Pro 1017, 1027, 1072 and 1216–1217, original CARLOS 1093, 1103, 1155 and 1318–1319.
* 2008, “Resp. Effect”: OSCAR 19 `formBCNewBorn2008pg1.jsp` 623, OSCAR Pro 625, original CARLOS `oscarResources_en.properties` 12653.
* 2008, the other words, OSCAR 19 `formBCNewBorn2008pg1.jsp` 527, 755, 757, 930 and 964, `formBCNewBorn2008pg2.jsp` 765 and 860, `formBCNewBorn2008pg3.jsp` 769 and 866; OSCAR Pro 529, 757, 759, 932 and 966, 767 and 862, 771 and 868. Original CARLOS has the right words in its message file.
* Source: The paper of both editions: “MEC. BELOW CORDS”, “RESP. EFFORT”, “GESTATIONAL AGE BY EXAM”. The register has the same points as N02, N03 and N04.
* How it was checked: Lines opened in all three; the paper of both editions viewed as a picture. The words of the new forms were read in the packages.

### COR-81 · BC labour and birth summary 2008

* OSCAR 19 935, 1079 and 1085; OSCAR Pro 937, 1081 and 1087; original CARLOS `oscarResources_en.properties` 12786 (Gasses).
* Source: The paper: “Abnormalities/Complications”.
* How it was checked: Lines opened or found by search in all three.
* The three words added later: OSCAR 19 861 (specifiy), 1006 (Dialated) and 1104 (Lacertation), OSCAR Pro 863, 1008 and 1106. Original CARLOS has the right words in `oscarResources_en.properties` 11937, 11960 and 12822.

### COR-82 · Self-management, twice

* OSCAR 19 918 and 984, original CARLOS 972 and 1043, OSCAR Pro 919 and 985.
* Source: Only one reading is possible.
* How it was checked: Lines opened or found by search in all three.

### COR-83 · Palliative care (`pall-care`)

* OSCAR 19 382, original CARLOS 401, OSCAR Pro 383.
* Source: Only one reading is possible.
* How it was checked: Lines opened or found by search in all three.

### COR-84 · HOME FAST (`home-fast`)

* OSCAR 19 720 and 821, OSCAR Pro 721 and 822.
* Source: Only one reading is possible.
* How it was checked: Lines opened in OSCAR 19 and OSCAR Pro; not found in original CARLOS.

### COR-164 · SF-36 for patients: heading of question 5

* Original CARLOS `formSF36.jsp` 755 shows the text `form.sf36.q4Prompt`, “… as a result of your physical health?” (`oscarResources_en.properties` 12998). The right text is there as `form.sf36.q5Prompt` (13003), and no page uses it. It is the same in the other four languages.
* OSCAR 19 `formSF36.jsp` 694–699 and OSCAR Pro 699: “… as a result of any emotional problems”. The caregiver form of CARLOS has it right too, `formSF36caregiver.jsp` 788. The differences register has this as A08.
* Source: The form's own unused text, and the other editions of the same form.
* How it was checked: Lines opened. New form: the sheet for new visits and the one for old visits were read; the old one says “The original wording of question 5 is unknown” (`alternates/unmarked`). The old sheet is only for a visit whose origin is not known. So a visit that the import has marked as coming from OSCAR 19 shows the words of OSCAR 19: package commit 00e3b04, not in a published package yet. The test “asks about emotional problems in a new visit, and a visit of unknown origin says that its words are unknown (COR-164)” passed when we ran it in Node.

### COR-165 · Function scale of the elderly in Polish

* `form.lateLifeFDI.function.aLittle` and `form.lateLifeFDI.function.some` are both “Troche”: original CARLOS `oscarResources_pl.properties` 13003 and 13004. The first package of the new form had the same two words (`locale/pl.json`). French, Spanish and Portuguese have two different words. OSCAR 19 has this page in English only.
* On three pages the new form leaves the heading “A little” in English in all languages. This was found with it and is corrected together with it.
* Source: The two answers count differently, so they cannot have the same name.
* How it was checked: Lines opened, the original page was not run in Polish. New behaviour: package commit 00e3b04, not in a published package yet. The two answers read “Troche (A Little)” and “Troche (Some)”. The tests of the package passed when we ran them in Node.

### COR-107 · “Save and Exit” asks although all is answered

* The page counts the ticked boxes between two numbered positions, `isFormCompleted`, OSCAR 19 `formScripts.js` 324–361. The positions were counted by a script in all three programs, with the same result.
* Function scale: the boxes of the additional page are 167–206, the check takes 166–205, `formlatelifeFDIfunction.jsp` 284 and 288. It leaves out the last box, “Cannot do” of question FD32.
* Intake information: the third page has seven questions (62–85). The check at the end asks for eight, `formintakeinfo.jsp` 184; the button to the fourth page asks for seven, 143.
* Cost questionnaire: the check starts at 31, `formcostquestionnaire.jsp` 124. The box “No” of the planned stay in hospital is 30. The button to the third page starts at 30, 110.
* The same checks: original CARLOS 295 and 298, 191, 134; OSCAR Pro 285 and 289, 185, 125.
* Source: The forms contradict themselves. In the last two the button to the next page counts correctly. The function scale leaves out an answer that it offers.
* Intake information, first page: the check asks whether the first page has the style `block`, `formintakeinfo.jsp` 171–187. It has this style only after somebody came back to it. Before, the check of all pages runs, with the eight questions of the third page. We ran the function of OSCAR 19 and original CARLOS in Node with all answers given: one message on the first page just after opening, on the third and on the fourth page; none on the fifth page and none after coming back to the first page. With only the first page filled in and somebody back on it, no message either.
* Another small difference there: the question about a large household comes on the first page also just after opening. The original asks it only after somebody came back to the page. By a second reviewer who ran both.
* How it was checked: Lines opened and positions counted. Not run in a browser.

### COR-108 · Function scale of the elderly: total score

* `calculateScore`, OSCAR 19 `formlatelifeFDIfunction.jsp` 302–323. Original CARLOS and OSCAR Pro have the same function, compared by a script. Each answer gives 1 to 5 points, so 32 answers give 32 to 160. The sum starts at 0 and is written also when nothing was ticked. Two ticks for one question are both added; only the save refuses them (“Please select one item only for each question”).
* The table has no column for the total, so it is not stored.
* Source: The form contradicts itself: 0 is not a possible total, and the save allows only one answer for each question.
* How it was checked: Lines opened. Not run in a browser.
* The 5 points in CARLOS: the function counts from box 6 to the number of all boxes less 45. `carlos-csrfguard.js` 594–623 puts one hidden field at the end of each form (`Owasp.CsrfGuard.properties` 401, `injectIntoForms = true`), so the count ends one box later, at “None” of FD7. We ran the function in Node with the boxes of the page (212 in each of the three programs): all 32 questions “Cannot do” and FD7 “None” give 32, and 37 with the hidden field. OSCAR 19 and OSCAR Pro do not add this field. Nobody has pressed the button in a running CARLOS yet.

### COR-98 · SF-36, spelling

* Caregiver: OSCAR 19 `formSF36caregiver.jsp` 974 and 1218 (“Some the Time”), 1378 (“Some what”), 694 (problmes), 518 (“one blocks”), 587 and 709 (“A litte of the time”; original CARLOS 650 and 801, OSCAR Pro 588 and 710); original CARLOS 1095, 1399, 1593, 785 and 572; OSCAR Pro 975, 1219, 1379, 695 and 519. Patient: OSCAR 19 and OSCAR Pro `formSF36.jsp` 976, 1220, 1380, 696 and 520. Original CARLOS has the patient page right.
* Source: The patient page of original CARLOS has the same questions with the right words, `oscarResources_en.properties` 13032, 12974 and 12998.
* How it was checked: Lines opened. No points or totals change.

### COR-99 · Self-assessment, spelling

* OSCAR 19 `formSelfAssessment.jsp` 303 and 304, OSCAR Pro 304 and 305, original CARLOS `oscarResources_en.properties` 12926 and 12927.
* Source: The intake form of original CARLOS asks the same with “do you have”, the same file 5525 and 5526.
* Languages: the French, Spanish, Polish and Portuguese questions are right and stay.
* How it was checked: Lines opened.

### COR-110 · Risk assessment, question 7

* OSCAR 19 `formselfadministered.jsp` 288–289, OSCAR Pro 288–289. Original CARLOS asks another question here, “Does a relative take care of you?”, `oscarResources_en.properties` 12442.
* Source: The sentence itself.
* How it was checked: Lines opened.

### COR-122 · Immunizations and allergies, spelling

* OSCAR 19 `formimmunallergy.jsp` 373, OSCAR Pro 369, original CARLOS `oscarResources_en.properties` 12032 (`form.immunAllergy.expiryDate`). The other languages of CARLOS have a correct caption.
* Source: The word itself; the box is the expiry date of the vaccine (`expiDate`).
* How it was checked: Lines opened.

### COR-135 · Medication history (`bpmh`), Polish labels

* Original CARLOS `oscarResources_pl.properties` 9658–9671: eleven labels end with “ź”, the character u017a. The English words end with a colon. OSCAR 19 and OSCAR Pro have no Polish words for this form.
* Source: Only one reading is possible.
* How it was checked: Lines opened, and the word list of the package read. The package test “no Polish label ends with a stray letter”, run by us, passed (package commit 268a2ff).

### COR-129 · Medication history (`bpmh`), spelling

* `oscarResources_en.properties` 8397 and 8395 in OSCAR 19, 8956 and 8954 in OSCAR Pro, 11220 and 11218 in original CARLOS.
* Source: The paper of the form has both headings right.
* Languages: the French, Spanish, Polish and Portuguese headings are right and stay.
* How it was checked: Lines opened; text of the paper read.

### Faults of the pull request itself

* Ticks of the study forms: the layouts have a print rule that takes away the tick which the browser draws (`appearance: none`), and nothing draws another one. The engine draws a tick only in boxes that are locked. We counted the rule by a script: 20 layouts of these 16 forms, because four of them have a second layout for old visits. The same rule was tried in Chromium on a small page: on paper the ticked and the empty box looked the same, and the locked one had its tick. We looked at the picture. The forms themselves were not printed. Corrected with engine commit 58d22fcaa8d, not in the pull request yet; not printed by us.
* BC antenatal record 2020: the new form left a question empty when its only rule was “take it from the chart each time”. The author of the correction describes this in commit 16a4a55b9, and says there that it was not run yet. That the pull request has 027282862 and not 16a4a55b9 was looked up in its history.
* Medication history: since 85dc5e1f3b2 the texts of a medicine are in a class that `BpmhDrug` extends, and the print of the original page asked only for what `BpmhDrug` declares itself, `PDFController.java` 780 (`getDeclaredMethods`). Lines opened in 981eea7fe. 24 tests of the original print found it. With bbd32bb4ee9 all 758 tests of this form passed, by the report of its author.
* Print that is refused: `JasperTextGuard` came with the new forms and stops the print instead of leaving a text out. Lines opened in 981eea7fe (`BcarPdf.java` 101, `Rourke2020PdfReport.java` 188). “C-section” is named in the message of commit dec56a86f; we did not run it in this state.
* Study number: it stands beside the buttons, and the engine does not print this row. In OSCAR 19 `formfalls.jsp` 226 it is part of the page. Read, not printed. Corrected with engine commit 440596ab0b7, not in the pull request yet. The package test for the study numbers of 18 forms passed when we ran it in Node; the paper was not printed by us.

## Open questions

**Q-05.** OSCAR 19 `WorkFlowInfo.java` 135 and `WorkFlowList.jsp` 159 call `calculateGestationAge`, which is one too high. The rules file `Rh_workflow.drl` tests <24, ≥24, ≥27, ≤28, >28 and >42.

**Q-06.** Lines opened in OSCAR 19 `formbchppg1.jsp` 111–113 (only `Pneu-C`) and 1090 (row “Pneumo vacc”).

**Q-07.** Lines opened in OSCAR 19: the caption of Form 14 (395) says “Date (day / month / year)”, Form 42 (373, 621) “(day/month/year)”; Form 1 has no such words.

**Q-08.** Page 1 of the paper and its print map were compared for COR-51. Lines opened in OSCAR 19 `formbcar2012pg1.jsp` 2454: the screen names only “Maternity pathway”.

**Q-09.** Lines opened in OSCAR 19 `formperimenopausal.jsp` 1052–1053, original CARLOS 1088–1089, OSCAR Pro 1053–1054. Source opened: [PMC3547645](https://pmc.ncbi.nlm.nih.gov/articles/PMC3547645) (2013): “Menopausal HT is not suitable for long-term prevention of CHD given risks of stroke, venous thromboembolism, and breast cancer”.

**Q-10.** Lines opened in OSCAR 19 `formbcinr.jsp` 450–462 (three targets), 500–503 (heading “Dosage Adjustments for Warfarin Maintenance Target INR 2.0-3.0”), 505–546 (rows, link `…/protoguides/gps/overanticoag.pdf`, note); OSCAR Pro 452–542, original CARLOS 462–560 with `oscarResources_en.properties` 3676–3692. The link did not answer on 22 December 2026 (503). Source opened: [BC Guidelines, Warfarin, effective 18 January 2023](https://www2.gov.bc.ca/assets/gov/health/practitioner-pro/bc-guidelines/doctorsbc-warfarin-guideline_v5.pdf), Table 3: “1.5 < INR < therapeutic range: No change in dose. If two consecutive INRs are low, increase weekly dose by 10-20%”. The rows below 1.5 and above the range are close to the form's. In CARLOS the link is shown only when the clinic has set its address.

**Q-11.** Lines opened in OSCAR 19 `FrmBCINRRecord.java` 118 (`observation_result_status='F'`), original CARLOS 228, the earlier native `NativeInrLabs.java` 121. Source opened: [HL7 table 0085](https://terminology.hl7.org/6.1.0/CodeSystem-v2-0085.html), code C: “Record coming over is a correction and thus replaces a final result”. New sheet: package commits 89ae5ef and 72dfd44; they need the status of each result, which the next version of the engine gives. We ran the 26 tests of `bc-inr.test.js` in Node, all passed, and a case of our own: 3.4 (final) and 4.3 (corrected) of one day. Results that are not final yet, and those that the laboratory marked as deleted or wrong (codes D and W), are left out without a word.

**Q-12.** Lines opened in OSCAR 19 `formchf.jsp` 1181–1195 (captopril, enalapril) and 1282–1294 (metoprolol). For the other medicines in these two lists only the highest dose counts. No current Canadian table could be opened.

**Q-13.** Lines opened in OSCAR 19 `formchf.jsp` 387–427 (`setNYHA`). Source opened: [American Heart Association](https://www.heart.org/en/health-topics/heart-failure/what-is-heart-failure/classes-of-heart-failure): class II “Slight limitation of physical activity”, class III “Marked limitation”. The classes depend on the degree of limitation, not on the kind of symptom.

**Q-14.** Lines opened in OSCAR 19 `formbcar2007pg2.jsp` 764–778 and `formbcar2012pg2.jsp` 529–543. Source opened: [EPDS sheet of New Jersey](https://nj.gov/health/fhs/maternalchild/documents/PPD-Edinburgh-Scale.pdf): “All ten items must be completed.” `NativeAntenatalScreening.java` 77 leaves the total empty only when nothing is answered. Register row B01 is the neighbouring case.

**Q-15.** Lines opened in OSCAR 19 `formCESD.jsp` 116–146.

**Q-16.** Original CARLOS `V1.0.2__on_data.sql` 17926–17927 (both `o_otherTests1`); “Bp” 17894–17895 and “Uti” 18005–18006 use lines 1 and 2.

**Q-17.** Original CARLOS `V1.0.2__on_data.sql` 17875–17877; the other seven hold `checked`.

**Q-18.** Original CARLOS `V1.0.2__on_data.sql` 17971–17972 (twice `stool c+s x1`), “Gastro” 17949–17950 (`c+s` and `c+p`). New form: the test for “Ibs” passed in both editions when we ran it in Node: the page says that the shortcut names the test twice and filled it in once.

**Q-19.** Original CARLOS `formchf.jsp` 513 (`labType=CHF`). In `V1.0.2__on_data.sql` the name CHF appears once, in the list of forms (17214), and never as a lab shortcut.

**Q-20.** Lines opened in OSCAR 19 `formVTForm.jsp` 1103 (hidden `BPDate`). The six readings without any date on the page are COR-11.

**Q-21.** `VTForm.xml` 133. Source opened: [Diabetes Canada, chapter 25](https://guidelines.diabetes.ca/cpg/chapter25): “LDL-C consistently less than 2.0 mmol/L”. The text is also the key under which older values are found, so only the visible caption may change. Other targets in the form (blood pressure, HbA1c <0.07) were not compared.

**Q-22.** `VTForm.xml` 95, 107–109, 184–187 and 197–200. No published source for the limits was found.

**Q-23.** Lines opened in OSCAR 19: `BpmhFormHandler.java` 466 calls `findByDemographicId(…, false)`, which looks only at “archived”; OSCAR Pro 391 and CARLOS `BpmhForm2Handler.java` 569 the same. Imported medicines: an import can store that the state is not known, `CdsClinicalNormalizationService.java` 87–90 and 827 and `Drug.setCdsCurrentness` in CARLOS. The next version of the engine passes this on, but the list does not show it.

**Q-24.** Lines opened in OSCAR 19 `formbcbirthsummo2008.jsp` 932–936; print map `bclb2008PrintCfgPg1.txt` 91–94.

**Q-25.** See COR-85.

**Q-26.** Lines opened in OSCAR 19 `FrmBCAR2012Record.java` 90 and 107. `NativeAntenatalWorkflow.java` 210 holds the message. Moved from “clear”: the original does this on purpose, and both ways are reasonable. The button of the originals: `syncDemo`, OSCAR 19 `formbcar2007pg1.jsp` 200, `formbcar2012pg1.jsp` 163. Read in the package: the button stands on all three pages.

**Q-27.** Lines opened in OSCAR 19 `formGrowth0_36.jsp` 218–228.

**Q-28.** Lines opened in OSCAR 19 `formGrowthChart.jsp` 39 and `formGrowth0_36.jsp` 40. `NativeGrowthWorkflow.java` 134.

**Q-29.** Lines opened in OSCAR 19 `growthChartBoyGraphic2.txt` (`__fEndX:19`); `NativeGrowthPdf.java` 137 and 194–195.

**Q-30.** Lines opened in OSCAR 19 `formGrowth0_36.jsp` 322–328 (“Birth to 24 Months”); `NativeGrowthPdf.java` 194–195.

**Q-31.** Lines opened in OSCAR 19 `formmmse.jsp` 214 and 351–353. Source opened: MMSE handout of the University of Toronto (“dlorw=3”).

**Q-32.** Lines opened in OSCAR 19 `formmmse.jsp` 304–322.

**Q-33.** Lines opened in OSCAR 19 `formperimenopausal.jsp` 405–406. Source opened: [HealthLink BC file 68e](https://www.healthlinkbc.ca/sites/default/files/documents/healthfiles/hfile68e.pdf): milk 250 mL (1 cup), 310 mg.

**Q-34.** Lines opened in OSCAR 19 `formannualmaleV2.jsp` 1073 and `formannualfemaleV2.jsp` 1119 carry the same words. Sources opened: [Canadian Cardiovascular Society 2006](https://pmc.ncbi.nlm.nih.gov/articles/PMC2570238): “Physicians should screen all men 40 years or older and all women who are postmenopausal and/or 50 years or older”; the [guidelines of 2009](https://pmc.ncbi.nlm.nih.gov/articles/PMC2782500) say the same. It stays a question because it sets a clinical limit.

**Q-35.** Lines opened in OSCAR 19 `formannualmaleV2.jsp` 1056, 1248 and 1298–1303; `formannualfemaleV2.jsp` 1102 and 1300. The items were not compared one by one with current guidance.

**Q-36.** Lines opened in OSCAR 19 `formcaregiver.jsp` 133–146 (runs only when a “Yes” box is clicked) and 475–479. A “No” that replaces a total: a second reviewer ran the function of both programs beside the new form. A saved total of 8 without ticks stays 8 in both when question 3 gets “No”, and becomes 0 in the new form. Since package commit 00e3b04, not in a published package yet, a typed or saved total stays. The test “is not replaced by a No” passed when we ran it in Node.

**Q-58.** `calculateScore`, see COR-108: a question without a tick adds nothing.

**Q-59.** Lines opened: without an open pregnancy the save always adds one, OSCAR 19 `FrmFormRHPreventionAction.java` 134 and 147–153, original CARLOS `FrmFormRHPrevention2Action.java` 163–181, OSCAR Pro 134 and 152. Original CARLOS refuses the save when the form was opened by a link that names a closed pregnancy (175–177). Not run.

**Q-60.** Lines opened in OSCAR 19 `formbcinr.jsp` 33 and 562–597 and `FrmBCINRRecord.java` 73–102, and in original CARLOS `FrmBCINRRecord.java` 161 ff. Without a saved sheet, `getLastLabDate` takes the last date of the patient’s latest sheet. The page places results only when the sheet is saved (`formId!=0`), and then it looks at this sheet alone. A sheet without a date starts at 20/04/2002. In the new form a second reviewer ran the case outside of a server with 21 and with 23 results: the new sheet had the oldest 20. The way round with the last row was run too.

**Q-61.** The chart goes through the table `encounterForm` and looks for saved records of each form in it, OSCAR 19 `EctDisplayFormAction.java` 96–135. The table is filled in original CARLOS by `V1.0.2__on_data.sql` 17205 and `V1.0.2__bc_data.sql` 22671. None of the six is in either of them, nor in the scripts of OSCAR 19 and OSCAR Pro (searched again in all of them, also in `caisi/initcaisidata.sql` and in `release/patch19.sql` of OSCAR 19). The Rh form is linked in `addRhInjection.jsp` 56 (OSCAR 19), and original CARLOS opens it in `RHWorkFlow.java` 163. A search of all pages and scripts of OSCAR 19 and original CARLOS found no link to the other five. The report of the rehabilitation study offers the satisfaction and the internet form for a report between two dates, `oscarReportRehabStudy.jsp` 68–69, but it does not open a record. The invoice shows an empty page to anybody but the person who saved it, `formInvoice.jsp` 47. The database scripts of the three programs do not create its table, so a saved invoice can exist only where a clinic has added it. Not run.

**Q-62.** See COR-101.

**Q-63.** See COR-134. Each save makes a new row, and the versions of one record have the same patient and the same `formCreated`. A 0 in the very first version can only come from a person, because the program stores nothing for an open question there. A 0 after a version without an answer comes from the program if page 1 or 3 was saved, and from the program or from a person if page 2 was saved. The score and the date of the scale on the sheet (`ar2_labEdinScore`, `ar2_labEdinDate`, on pages 2 and 3) are typed by hand and speak for a scale that was done, and so do the follow-up ticks beside them. The notice for clinics is `review/edinburgh-scale-zeros.md`.

**Q-71.** See COR-166 and COR-171. Each save adds a row to `formRourke2017`, and nothing deletes or changes an older one: the run above left the first version as it was. The new form was not looked at for this question.

**Q-64.** What the forms write besides their own record, and what each program asks for. “Forms” is `_form`, “w” means the right to write, “r” to read. Every new form also needs the right to read the patient. Lines opened; nothing was run with other roles. The WorkSafeBC report stands in the table only for comparison. It is no question: its original asked for the right to billing alone, and the new form does the same from package commit e43b354 on, with the next version of the engine. We read the commit; its browser tests were not run by us.

| Form | What it writes or needs | New form asks for | OSCAR 19 asked for | Original CARLOS asked for | Delivered roles that could do it before and are refused now |
| --- | --- | --- | --- | --- | --- |
| WorkSafeBC report | The report, for the claim | Billing w to save, billing r to open, and patient r, with the next version of the engine. Until then forms w, billing w, patient r | Billing w (`formwcb.jsp` 31) | Billing w (`WCBAction22Action.java` 96), billing r to open (`ViewWCB2Action.java` 76) | **Locum, psychiatrist, receptionist**, until the next version of the engine |
| Vascular tracker, “Save and Exit” | Measurements, also the ticks for the diagnoses | Forms w, measurements w; billing r for the line about the flu shot, which neither original asked for | Forms w (`FrmFormAction.java` 97) | Forms w (`FrmForm2Action.java` 165) and patient w (168) | None |
| Rh immune globulin | An injection in the preventions; the pregnancy on the work list | Forms w; preventions w for an injection | Forms w (`FrmFormRHPreventionAction.java` 105, `FrmFormAddRHWorkFlowAction.java` 57) | Forms w (`RhFormRequestGuard.java` 29) | None |
| BC antenatal record 2020, Rourke 2017 and 2020: window for a measurement | One measurement, when somebody asks for it | Forms w, measurements w | Patient w (`MeasurementDataAction.java` 228) | Patient w and measurements w (`MeasurementData2Action.java` 560–565) | None: the forms themselves need forms w |
| Best possible medication history | Nothing in the chart; it reads prescriptions and allergies | Forms w, prescriptions r, allergies r | Forms r to open the page (`formBPMH.jsp` 45); the save itself asked for nothing | Forms w, patient r | None |

* The delivered roles: `secObjPrivilege` in `V1.0.2__on_data.sql` and `V1.0.2__bc_data.sql` of CARLOS and in the scripts of OSCAR 19 and OSCAR Pro. Forms, measurements, preventions and allergies: only “doctor”. Billing: doctor, locum, psychiatrist, receptionist. Prescriptions: doctor, locum, psychiatrist. Later scripts of CARLOS change nothing in this. What a clinic has changed itself cannot be seen from here.
* No other form of the 61 writes a measurement, a prevention, a reminder, a diagnosis or an allergy into the chart. This is a search in the lists of what the packages may do.

**Q-67.** Every save adds a row: `FrmRecordHelp.java` OSCAR 19 88–94, original CARLOS 172–181. The list of records is sorted by the number of the row, newest first (OSCAR 19 `EctFormData.java` 198). Lines opened. New forms: `docs/native-forms/spec/runtime.md`, “Which record is changed”; the words are `form.engine.notice.newer` and `form.engine.rule.newer` in `oscarResources_en.properties`. The test `shouldAsk_beforeAnOlderRowBecomesTheNewest` (`FormLifecycleIntegrationTest`) was read, not run by us.
A related rule, no question: when the laboratory corrects a result while the form is open, the save stores what the clinician saw, and the next opening shows the corrected one (the same page of the specification, read).

**Q-69.** By a second reviewer, from the source of the engine: the number has no value, the page says “The study number could not be read.”, and the record gets an empty text, not “N/A”, which means that the patient is not in the study. Not run. “Try again”: package commit 00e3b04, not in a published package yet. The tests for 18 forms passed when we ran them in Node.

**Q-70.** The columns `refused` and `never` of `preventions` are `char(1) DEFAULT '0'` and may be empty (NULL): OSCAR 19 `oscarinit.sql` 12513 and 12515, original CARLOS `V1__baseline_schema.sql` 10122 and 10124.

* The import: `scan_primitive_columns` in `scripts/migration/o19/generate_manifests.py` 1117 lists the columns that the Java class of CARLOS cannot read when they are NULL, and the import program writes an empty text into them (`primitive_fallback`, `o19etl.py` 565–595 of `carlos-ctl`). `deleted`, `never` and `refused` of `preventions` are on the list (`o19map_schema.json`, state of this pull request, 25423).
* The dashboards, `src/main/resources/indicatorXMLTemplates`, compare `p.refused = 0`: `breast cancer.xml` 73, `cervical_cancer.xml` 74, `childhood_immunization.xml` 87, 98, 109, 120, 131 and 142, `colorectal_cancer.xml` 77 and 91, `flu_immuzation.xml` 62, `pneumococcal_immunization.xml` 58, `smoking.xml` 113 and 149, `childhood_immunization_bonus.xml` 90, 102, 114, 126, 138 and 150, `flu_immunization_bonus.xml` 70. OSCAR 19 has the same lines. The bonus pages for breast, cervical and colorectal cancer use `IFNULL(…, -1) = 0`, with the same effect. No template looks at `never`. They all compare `deleted = 0` too, so an entry whose mark for “deleted” was NULL is counted after the import as well.
* Run by us in MariaDB 11.8 with made-up rows: `'' = 0` is true and `NULL = 0` is not. The part of the influenza query that looks for the vaccine finds the row with the empty text and not the one with NULL.
* The screen: `PreventionData.java` of CARLOS 510 and 676 gives “0”, given, for everything that is not refused, ineligible or done elsewhere; OSCAR 19 313 and 591 does the same. But OSCAR 19 cannot read a NULL there at all. We ran its version of Hibernate alone: it refuses to put NULL into this field. By that, the page with the preventions of such a patient ends with an error in OSCAR 19. The page itself was not run. So such rows should be rare.
* The list for other programs: `PreventionTo1.java` 168 throws “Unknown prevention status”, and the list is made in one go (`AbstractConverter.java` 61–66), so one such row stops the list of the patient. Read, not run. The new forms: `PreventionListOperation.java`, state `unknown` (read).
* To count them in OSCAR 19 before the import: `SELECT COUNT(*) FROM preventions WHERE refused IS NULL OR refused NOT IN ('0','1','2','3')`.
* Built with commits 174efda6cbe and 486c2bc7047, not in the pull request yet: an entry whose place is NULL, an empty text or a blank is shown as “Status not known” (`lacksOutcome`, `Prevention.java`). It counts neither as given nor as refused in the reports, and the messages to other systems (FHIR, DHIR) say “unknown”. Read, not run; the tests for it, also on MariaDB, wait to be run.
* The import writes an empty text, and the program reads that as a blank. We ran the class of Hibernate 7.4.14 alone that does this, with its rules for MySQL: an empty text gives a blank, and NULL gives nothing. That is why the second commit was needed. The import keeps the empty text until the next version of `carlos-ctl`, engine commit 75f5ed09d6c.
* Pages that still show such an entry as given, by the source: the print of the chart (`CaseManagementPrintPdf.java` 331), the list of preventions in the rich text letter (`RtlPreventions2Action.java` 150), the old page for Rh injections (`RhInjectionDisplay.jsp` 102) and the SOAP list, which has only “refused: yes or no” (`PreventionTransfer.java`).

**Q-72.** `formInvoice.c_phn` is `varchar(20)`, `V1.0.59.102__preserve_optional_invoice_history.sql` 36. The files for the database in OSCAR 19 and in the reference state of original CARLOS do not have this table. So an OSCAR 19 database has it only where a clinic made it. The page puts the number, the version and the type in brackets into the box, `FrmInvoiceRecord.java` 43 in OSCAR 19 and in original CARLOS. In the chart the number alone can have 20 characters (`demographic.hin`, `V1__baseline_schema.sql` 2435 and 2504).
* The import: `carlos-ctl` 1.5.5, `o19forms.py` 59–66 and 113, compares the type of each column and stops with “incompatible native form column types or nullability”. The state of 1.6.0 that we have does the same.
* The other forms: the migration `V1.0.59.108` widens 13 columns of `formLabReq`, `formLabReq07`, `formLabReq10`, `formConsult` and `formCounseling` (eight of them to 40 characters). `formInvoice` was taken out of it with engine commit 65ac3400879, not in the pull request yet. `database/mysql/migration/README.md` has the reason.
* The new form: the package takes 40 characters (`form.json`), and the save of a text that is longer than its column is refused (“… is too long to be saved”). If the package takes only 20, a longer health number is left out with a notice (`docs/native-forms/spec/runtime.md` 123). Read, not run.

**Q-73.** The window that saves the reading has an empty text for the position: `demographicMeasurementModal.jsp`, original CARLOS 124, OSCAR 19 48, OSCAR Pro 23. The save takes what the window sends and does not look at the list of the clinic, `MeasurementData2Action.java` 358 in original CARLOS. The blood pressures that come with the program: original CARLOS `V1.0.2__on_data.sql` 34997, only “sitting position”; OSCAR 19 `oscardata.sql` 1439, four of them. The new form names no position (`bc-ar-2020`, `behaviour.json`). The engine then takes the only one that the clinic has, as the author of the engine reports. With engine commit 164a19b138b, not in the pull request yet, the form has to name it, so an answer is needed. A clinic whose data came from OSCAR 19 can have more than one. Read, not run.

**Q-74.** The setting stands in the original pages only, not in a properties file: double click on the box of the hospital in OSCAR 19 `formbcarpg1.jsp` 697, `formbcar2007pg1.jsp` 947 and `formbcar2012pg1.jsp` 971; the 2020 page, see COR-173. The new form of 2003 has the double click (`bc-ar`, `behaviour.json` 1549). The published package of 2020 does not name the setting; package commit 8555015 fills it into a new record only. We ran the package test for it, and it passed.

**Q-66.** The function of OSCAR 19 was copied out and run alone, see COR-05: 29 February 1964, seen on 28 February 2026 “61 years” and on 1 March “62 years”; 29 February 2024, seen on 28 February 2026 “24 months”. Original CARLOS compares month and day in the same way: `UtilDateUtilities.java` 185; `Demographic.java` 1451–1495 with `Utility.java` 727–798 and 823–846. So do OSCAR 19 `UtilDateUtilities.java` 277–300 and `DateUtils.java` 748–751. Read. The age of the mother at the due date, `calcAgeAtEDD` of the antenatal records 2007 and 2012 (OSCAR 19 `formbcar2007pg1.jsp` 513–535, `formbcar2012pg1.jsp` 473–495), was run alone in Node: born on 29 February 1996, due on 28 February 2027 gives 30, due on 1 March gives 31.
The other way in CARLOS: `CivilAgeCalculator.java`, a class of December 2026 that calls itself “Provisional rule pending clinical review”, used by the pages of Rourke 2017 and 2020. The reference `d09ece3da` does not have it. `getNumMonths` (OSCAR 19 `UtilDateUtilities.java` 240–253) adds one month after the other and also stops at the last day of a month; read.
New forms: decided on 22 December 2026 to do as the originals; engine commit 21056f88fd0. We ran the class `CivilDates` of the engine alone: 29 February 1964 gives 61 years on 28 February 2026 and 62 on 1 March. The packages `mmse`, `annual` and `bc-newborn-2008` gave the same in Node with an engine that has this commit. The Java tests were not run yet. Two package tests (`annual.test.js`, `mmse.test.js`) still expect the birthday on 28 February and fail with this engine; they have to follow.

**Q-65.** See COR-148. A right list can have two numbers when charts are merged: OSCAR 19 reads the medicines and allergies of the charts that were merged into the opened one too, each with the number of its own chart (`DrugMergedDemographicDao.java` 52, `AllergyMergedDemographicDao.java` 49, called by `BpmhFormHandler.java` 466 and 631). `DemographicMerged.java` allows several steps (146–160) and an undo (`deleted`). The query follows up to four steps from each side. Read, not run in the program.

**Q-37.** Lines opened in OSCAR 19 `formselfmanagement.jsp` 212–234, 244–253, 289–300 and 303–314. Tangible help: `tangibleScore`, OSCAR 19 273–280, original CARLOS 280–287, OSCAR Pro 274–281. It counts the ticked “Yes” boxes and asks for no lowest number of answers. The three functions were run in node: one “Yes” and six empty rows give 1, seven times “No” gives 0. The page asks for “Yes or No for each category” (716) and gives a range of 0 to 7. The score for cognitive symptoms of the same form does refuse more than two missing answers (257–271). New form: package commit f3d7ef6, test “Q-37”, run by us without a server, passed. An answer that is taken back: a second reviewer ran both. “Yes” at emotional support, ticked and taken back, gives 0 in the original and no score in a new record; in a saved record the new form gives 0. Since package commit 00e3b04, not in a published package yet, the score goes away with the last answer of its part, also in a saved record. The test for this passed when we ran it in Node.

**Q-38.** Lines opened in OSCAR 19 `formselfmanagement.jsp` 289–300 and 303–314, replayed for 5.5 and 18.5 (score 1). The columns are `int(4)`. SQL statements on a test database stored 5.5 as 6, 18.5 as 19 and 47.5 as 48. This was not done with the database driver of the original program. By this reading an old record can have 6 hours beside the score for “none”; no such record was seen. New form: package commit f3d7ef6, test “Q-38”, run by us without a server, passed.

**Q-39.** Lines opened in OSCAR 19 `formfalls.jsp` 124–129 (`fallenLast12MY`).

**Q-40.** Lines opened in OSCAR 19 `formcostquestionnaire.jsp` 213–214 and 300–301; 185, 412, 472 and 496 say 9 months. Moved from “clear”: the plan of the study that the questionnaire belongs to was not found.

**Q-41.** Fact Sheet 5 of the Information and Privacy Commissioner of Ontario (April 2005) refused a direct read (403). The statement comes from a search result and must be confirmed. The menu: `encounterForm` has the form with the position 0, which means hidden: original CARLOS `V1.0.2__on_data.sql` 17287 and `V1.0.2__bc_data.sql` 22707, OSCAR 19 and OSCAR Pro `caisi/initcaisidata.sql` 2053. A clinic can show it under “Select Forms”.

**Q-42.** Lines opened in OSCAR 19 `PatientNotSeen.txt` 1 and `PsychosocialIssues.txt` 30–31.

**Q-43.** `bchpPrintCfgPg1.txt` holds 2 pneumococcal, 5 Td, 3 hepatitis A and 3 hepatitis B places. `NativePassportPdf.java` 74 and 160–171.

**Q-44.** Lines opened in OSCAR 19 `formannual.jsp` 49–57 and `formannualV2.jsp` 48–56. `NativeAnnualWorkflow.java` 97.

**Q-45.** Lines opened in OSCAR 19 `formannualfemaleprint.jsp` 400–453; in `formannualfemale.jsp` 677–712 the boxes are switched off.

**Q-46.** Answered: see COR-118.

**Q-47.** Print map `sex : left, 438, 165`; the check of the paper is from an earlier search. Two smaller points of the same finding need no decision: the caption WCB (the paper says WSIB) and an unused place for the stool blood test.

**Q-48.** Lines opened in OSCAR 19 `WCBForm.java` 80–103; captions in `formwcb.jsp` 574–745.

**Q-49.** Lines opened in OSCAR 19 `ViewWCBAction.java` 106–107, original CARLOS `ViewWCB2Action.java` 116–117. `WcbProjection.java` 140.

**Q-50.** Lines opened in OSCAR 19 `FrmConsultantRecord.java` 103; `NativeRowPrefill.java` 86. The Ontario rule on the title was seen only in a search result. The name is a hidden box and a heading, OSCAR 19 `formConsultant.jsp` 87 and 94–97. The earlier sentence on this page, that it can be changed by hand, was wrong.

**Q-51.** Text of `bpmh_template_marked.pdf` read; `CounselingNoteForm.pdf` holds one picture, the crest was seen by an earlier search.

**Q-52.** Lines opened in OSCAR 19 `formbcbirthsummo.jsp` 979.

**Q-53.** The form was filled with the keyboard in the running programs, original CARLOS and OSCAR 19 Stable 2026 build 5040, with the same results. Two trials in one hand, two trials in the second hand, and one trial typed and deleted: the average shows “NaN”, the save is refused with “Only numeric value is valid in the highlighted field(s)”, and nothing is stored. One hand with three trials is saved. A hand with exactly one trial left in it was not tried; by the source it gives the same result. See also COR-90.

**Q-55.** See COR-94. Of the pages outside the forms, one was looked at in the running original CARLOS, a page of the provider's schedule: no statement. The rest follows from the order in `web.xml`.

**Q-56.** The boxes were counted in the new forms and compared with the source of OSCAR 19 and original CARLOS. All of them can be typed, no page names them in a date check, and their columns hold text of 10 to 70 characters. No form was run for this.

* Dates of the five earlier pregnancies, `pg1_obHistDate1` to `pg1_obHistDate5`, in `bc-ar`, `bc-ar-2007` and `bc-ar-2012`. Their calendar writes only a month and a year.
* `bc-ar` also: when contraception was stopped, `pg1_stopDate`. The editions 2007 and 2012 check this date.
* `bc-birth-sum-2008`: due date `pg1_EDD` and date of the decision `delDecisionDate`.
* `bc-newborn-2008`: due date `EDD`, form date `pg1_formDate`, birth date `Section4Birthdate`, and the dates of examinations, screenings and progress notes on the three pages, 30 in all.
* `growth-0-36m`: due date `edc`, OSCAR 19 `formGrowth0_36.jsp` 361–362, original CARLOS 382–383. The original page calculates the age from this text without a check. The new form calculates none from a text that is no date, and says so (COR-147); the text can still be saved.
* In original CARLOS these boxes have the calendar of COR-95. It changes or empties the text there. In the 2012 record this was seen in a browser: a year alone is removed, see COR-95. By the source OSCAR 19 keeps the text.

**Q-57.** 85 JSP files of original CARLOS load `calendar-setup.js`, 41 of them in the folder of the forms. That number alone says little, because many attach no calendar to a box, or only to a read-only box. The 44 files outside the forms were therefore read one by one, twice and separately, with the same result:

| Files | What they do |
| --- | --- |
| 16 | store a date from a box that can be typed into |
| 4 | use such a date only as a filter of a report: `PreventionReporting.jsp`, `ReportDemographicReport.jsp`, `reportConfiguration.jsp`, `fieldnotereport.jsp` |
| 2 | show the document boxes of `showDocument.jsp`: `Index.jsp`, `documentsInQueues.jsp` |
| 8 | attach it to read-only boxes only, among them `billingON.jsp`, the WCB pages and the user accounts |
| 2 | are editors that build eForms with this calendar |
| 12 | load the file and attach nothing, among them `AddPreventionData.jsp` and the pages to add and edit a patient |

The 16 files that store the date:

| Page | Box |
| --- | --- |
| `AddReaction2.jsp` | start date of an allergy |
| `AddMeasurementData.jsp`, `Measurements.jsp` | date of a measurement |
| `showDocument.jsp`, `MultiPageDocDisplay.jsp`, `incomingDocs.jsp`, `addedithtmldocument.jsp` | observation date of a document |
| `editDocument.jsp` | observation date and received date of a document |
| `CreateLab.jsp` | request date and date of birth, and through `CreateLabTest.jsp` the date of a result |
| `DisplayWaitingList.jsp` | on the list since |
| `adjustBill.jsp` | service date and debit request date of a claim correction, BC |
| `billingBC.jsp` | last day of service; only the day, two characters. Its other dates are read-only |
| `billingONDisplay.jsp` | billing date and admission date of a claim correction, Ontario |
| `billingShortcutPg1.jsp` | admission date |
| `billingON3rdPayments.jsp` | payment date |
| `uploadEntryText.jsp` | start of the login agreement |

Only the allergy page was run. The others were read. Only the allergy page invites a shorter date. eForms were not looked at: some load the same file, for example the Ontario laboratory form in `release/ontarioLab.sql`.

The start date of a custom allergy (`AddReaction2.jsp`) was run in original CARLOS, in a browser, on 22 December 2026, with a made-up patient:

| Typed | In the box when “Add Allergy” is pressed | Message |
| --- | --- | --- |
| 2019-05-17 | 2019-05-17 | none |
| 2019-05 | **2019-05-01** | none |
| 2019 | **2019-01-01** | none |
| 2026-02-30 | **2026-03-02** | none |
| 2026/02/14 | 2026-02-14 | “Invalid Start Date” |
| 14/02/2026 | **2026-01-01** | “Invalid Start Date” |
| 02/14/2026 | **2026-01-01** | “Invalid Start Date” |
| 05/2019 | **2019-01-01** | “Invalid Start Date” |
| unknown | empty | “Invalid Start Date” |

Where the message came, the changed date already stood in the box. “Add Allergy” was pressed once more after the message, and the row with the changed date was stored. The nine stored rows were read: they have the dates of the table, and none has a mark. CARLOS can mark a date as “year only” or “year and month” (table `partial_date`). It writes no mark here, because the page already sent a whole date.

Old allergies that have such a mark were tried as well, four made-up ones, two with 2012 and two with 2012-05. “Modify” and saving kept the date and the mark when nobody touched the date box. When the box was only entered and left, nothing typed, the new version had 2012-01-01 or 2012-05-01, no mark, and there was no message.

These records can be found, because “Modify” keeps the earlier version in the archive, with its mark. The query lists the allergies whose earlier version had a mark, that have none themselves, and that have the first day of the same year or month. It is a list to check:

```sql
SELECT n.allergyid, o.allergyid AS earlier, m.format
FROM allergies o
JOIN partial_date m ON m.table_name = 1 AND m.field_name = 1 AND m.table_id = o.allergyid
JOIN allergies n ON n.demographic_no = o.demographic_no AND n.DESCRIPTION = o.DESCRIPTION
  AND n.start_date = o.start_date AND n.allergyid > o.allergyid
LEFT JOIN partial_date x ON x.table_name = 1 AND x.field_name = 1 AND x.table_id = n.allergyid
WHERE o.archived = 1 AND n.archived = 0 AND x.id IS NULL;
```

It was tried on a copy of ten rows of this run in a small test database (SQLite, not MariaDB), and it found the two changed ones and nothing else. It does not find an allergy that was entered new with a year alone.

## Additions to earlier rows

**COR-01, addition**. OSCAR 19 `FrmLabReqRecord.java`, method `getFormCustRecord`: every lookup of a clinician stands inside `if (!demoProvider.equals(""))`. Lines opened in OSCAR 19; original CARLOS 114 and OSCAR Pro the same by an earlier search. The 2007 and 2010 classes look up the signed-in clinician without this condition.

**COR-02, addition**. The same method ends with `clinicDao.getClinic()` and sets clinicName, clinicProvince, clinicAddress, clinicCity and clinicPC for new and saved orders alike. Lines opened in OSCAR 19 (`FrmLabReqRecord.java`, end of the method). Other editions by an earlier search: 2007 at 212–219, 2010 at 194–198, original CARLOS 191 and following, 183 and following, 191 and following. In 2010 the page also rewrites the letterhead when it opens (`formlabreq10.jsp`).

**Rh immune globulin, date of an injection.** `AddPreventionAction.java` of OSCAR 19 (129–137 and 266–267) and OSCAR Pro (146–150 and 297) and `PreventionData.java` of original CARLOS (125–147 and 159–171) store a year, or a year and a month, with a mark that the rest is not known. Lines opened, not run. New engine: commits 1e56e522267 (a field that takes a day, a month or a year) and 5efb8e451fb (the chart keeps what is known, with the same mark). The window: package commit b6e8293, with a browser test for 2015, 2015-03 and 2015-03-09 and for five entries that are refused. We read all three and ran none. By its author, the tests of 5efb8e451fb passed, also on MariaDB for Ontario and BC: a year, a month and a day are stored, read and corrected as they were entered. Nobody has used the window on a server with package, page and engine together yet.

**Medication history, a medicine without HOW or WHY.** OSCAR 19 `formBPMH.jsp` 279–298 marks the empty cell in red, and 353–381 then leaves out both buttons, “Print” and “Save”. Original CARLOS writes “Unavailable” and keeps the buttons (451–453, 473–475 and 566–575). Lines opened, not run. New form: the check `medicationData` refuses the save (read).

**Two answers that exclude each other, addition** (see also COR-159). `treatment-preference`: the three boxes are the positions 6, 7 and 8 of the page, and the check looks at 7 to 9, `formtreatmentpref.jsp` OSCAR 19 78; counted by a script, the same in all three programs. OSCAR 19 `formadfv2.jsp` 54–67 and 367–372, original CARLOS 371–376: two boxes with names of their own, and a click on one clears the other. `formchf.jsp` 386–446 (OSCAR 19): the four classes are cleared before one is set, and a dose sets one box “target dose” and clears the other. Lines opened. A second reviewer ran saved records with two marks in the packages `adfv2` and `chf` outside of a browser. That the screen and the paper show only “NO” was read, not seen.

**Q-02, addition.** OSCAR 19 `formchf.jsp` 455–458: `year-document.forms[0].birthDate.value.split('/',1)`, and no estimate when the result is below 18 or above 85. Lines opened.

## What nobody looked at

From the two searches that this list is based on. A form that is not named here was read, but not proven right.

* The searches did not run the forms: no server, no database, no automated test.
* Scripts that compared field names do not see names that program code builds.
* BC antenatal record 2020: the attachments page and the lower visit rows of the print of page 2.
* BC newborn record 2008: the sheet of page 3. BC antenatal record 2003: the combined print of page 3. BC antenatal record 2007: the overlay of the score page.
* Newborn record 2008: “Save” does not check dates in the original, because the check is switched off; “Save and exit” does check them. It looks deliberate. This was read by one search only.
* Annual exam, first version: searched for numbers, not read line by line.
* Growth percentile curves were not compared with the WHO tables.
* Questionnaires were not compared item by item with the publishers' manuals: satisfaction, caregiver strain, self-efficacy, self-management, late-life function and disability, SF-36, risk assessment, treatment preference.
* Limits of the Edinburgh scale, the SPPB and the MMSE, and the waist and BMI limits of Annual V2, were not checked against a source.
* Vascular tracker targets other than LDL, and the target doses of the heart failure form, were not compared with current guidelines.
* Chart checklist, position hazard, self-assessment, intake information and internet access: only text and field names were read.
* French text, fax output and long continuation pages of the medication history.
* Forms outside the 61. One mistake was seen by chance. In the Ontario antenatal record 2017 of OSCAR 19, pages 3 and 4 have the first and the last name crossed: the box “Last Name” shows the last name and saves it as the first name, and the other way round (`formAR2017Record3.jsp` 683 and 686, `formAR2017Record4.jsp` 677 and 680). OSCAR Pro has it on page 4 (225 and 228), and its page 3 shows the first name under “Last Name” (234). Original CARLOS has no such page. Lines opened. It matters when such records are imported.
