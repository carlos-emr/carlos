<!-- SPDX-License-Identifier: CC-BY-4.0 -->
<!-- Copyright (c) 2026 CARLOS Contributors -->

# Evidence for the corrections from COR-06 on

The corrections are listed in [Corrections for clinical review](corrections-for-review.md).

Line numbers: original CARLOS is `d09ece3da`, OSCAR 19 is Stable 2026 build 5040, OSCAR Pro is the reference
copy used for this work. “Lines opened” means that the lines were read in the source for this page. “Replayed” means that a small copy
of the routine was run in node or Python. Where a running program, a browser or a database was used, the entry says so.

**“Original CARLOS” always means CARLOS without the corrections of this pull request.** This also holds for the faults that this
pull request corrects in the original pages too (the list is at the top of the review list). Lines, runs, papers and comparisons
of the original pages are from that state, not from a corrected page.

**States of CARLOS.** Most lines were read in d09ece3da of `main` (17 December 2026). We compared the files of the forms (pages, their
program, print lists) of that state with the head of `release/2026.08` on 22 December 2026 (b6c38a0af1c) by script, without comments
and blanks. Seven files differ: the correction of COR-166 (2), the rights message of the medication history form (1), and four
small classes of Rourke 2017 and 2020 that were written again. Every box of the pages of 2017 and 2020 is in both lists of names. The published
2026.08.0-beta11 (tag 536d595425e, 22 December 2026) differs from d09ece3da only in the first three of these files; the others are the same
to the letter, also the common print program and the typefaces. So what this page says about the forms of original CARLOS holds for
both, except COR-166. The line numbers of the release line can differ by a few lines.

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
* Original pages of CARLOS: the 16 study forms and the three laboratory requisitions (COR-209) take no such date any more. The others are question Q-83.

### COR-148 · Best possible medication history: lists of two patients mixed

* `JsonUtil.java` (`form/pharmaForms/formBPMH/util`) has one list for the whole program, `private static final JSONArray jsonArray`: OSCAR 19 41, OSCAR Pro 42. `pojoCollectionToJson` empties it, fills it and turns it into text, without a lock (OSCAR 19 48–62). A second request in between empties the list of the first one or adds to it.
* `BpmhFormHandler.saveFormHistory` calls it for the medicines and again for the allergies: OSCAR 19 281 and 286, OSCAR Pro 258 and 262. This happens at “Save” and when a new list is printed, `BpmhFormRetrieve.java` 95 and 137.
* A second place, only read: `BpmhFormRetrieve.java` 56 keeps the object that does the work in a field of the action. Struts 1 has one action for all requests, so two requests at the same moment can use the object of the other one. Then a whole list can go to the wrong place.
* Original CARLOS is not concerned. It makes a new list for each call (`JsonUtil.java` 60–76), and each request has its own action (`BpmhFormRetrieveController.java` 75). Lists that come from OSCAR 19 are shown as they were stored.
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

* The other pages do not touch it: in the same database another record kept its hospital through the saves of the other pages. The published 2026.08.0-alpha1, beta10 and beta11 and `release/2026.08` (b6c38a0af1c, 265–267) still ask for the setting in this box (read on 22 December 2026).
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
* Original page of CARLOS: corrected in this pull request with commit 1d2b8544bbd. The box shows the stored hospital. The setting `BCAR_hospital` fills it only while none is stored, and without the setting it is empty. A stored “null” gives an empty box and nothing on paper, without the sentence of the new form; the next save of page 2 does not carry the word on, and the version before keeps it. By its author's report the 17 tests of the pages passed; 11 of them fail with the pages before.

### COR-177 · BC antenatal records 2012 and 2003: type of an earlier birth

* 2012, box `pg1_deliType1`, `maxlength` 15: OSCAR 19 `formbcar2012pg1.jsp` 1284–1286, OSCAR Pro 1286, original CARLOS 1469–1471. The boxes of births 2 to 5 have 30 (OSCAR 19 1347, 1405, 1462 and 1520), and so has the column of all five (`oscarinit_bc.sql` 1731). The edition 2007 has 30 in all five boxes and in the columns.
* A choice from the list of the page is put into the box by a script, and then the limit of 15 does not count.
* 2003: the five boxes and their columns hold 15 (`oscarinit_bc.sql` 1029, original CARLOS `V1.0.1__bc_schema.sql` 162), and the list of the page offers “Vacuum and Forceps” and “Forceps Trial and C-section” (OSCAR 19 `formbcarpg1.jsp` 607 and 612).
* Source: The form contradicts itself: its own list has choices that its own box or column cannot take.
* How it was checked: a second reviewer ran both forms with a made-up patient, and we read the stored answers and the PDF files. 2012, typed: “Forceps Trial a” in the record and on paper, in OSCAR 19 (Stable 2026 build 5040) and in original CARLOS (d09ece3da). 2012, chosen from the list: stored whole in both. 2003, chosen from the list, original CARLOS: “Forceps Trial a”, “Vacuum and Forc” and “C-section” were stored and printed. By the report the page had the whole words until the save, and there was no message. 2003 in OSCAR 19, run later with the same choices: the same three texts were stored and printed. OSCAR Pro was not run; its list and its columns are the same. The database cuts too long text without a word (see COR-89). One that is set to refuse it would refuse the save.
* New form: 2012 takes 30 characters (`form.json`). 2003 keeps the limit of the column; when a longer text is chosen or typed, a message says: “… is longer than the 15 characters that this record can keep here. Type a shorter form.” Read in the package, not run. The migration `bc/V1.0.59.109__widen_birth_types_of_antenatal_2003.sql` of this pull request (e008d690dd0) makes the five columns of 2003 30 characters wide, and the next form package lets the boxes take 30. A choice that was cut before stays cut.
* Two queries for clinics, for reading only. They list the records with a type of exactly 15 letters. We ran both on the test databases of the comparison. The first found the made-up record of OSCAR 19. The second found the made-up records of both programs, two in OSCAR 19 and one in original CARLOS. The result names patients: handle it like a chart.

```sql
SELECT demographic_no, ID, formEdited, pg1_deliType1 FROM formBCAR2012 WHERE CHAR_LENGTH(pg1_deliType1) = 15;
SELECT demographic_no, ID, formEdited, pg1_deliType1, pg1_deliType2, pg1_deliType3, pg1_deliType4, pg1_deliType5 FROM formBCAR
WHERE 15 IN (CHAR_LENGTH(pg1_deliType1), CHAR_LENGTH(pg1_deliType2), CHAR_LENGTH(pg1_deliType3), CHAR_LENGTH(pg1_deliType4), CHAR_LENGTH(pg1_deliType5));
```
* The migration is for BC only; the table does not exist in Ontario. Its author compared all columns of the 61 forms with the longest choice of their own list and found no other one that is too short. For nine forms this was compared only with the new form, not with the original page. We did not repeat it.
* Original page of CARLOS: corrected in this pull request with commits 1d2b8544bbd, e008d690dd0, 8e79ac79971 (its place on the paper of 2003), 724f92cf411 (no broken words) and 105320f7a1e (its place on the paper of 2007 and 2012). The boxes of all five births take 30 characters, in 2003 and 2012. The migration `bc/V1.0.59.109` widens the five columns of 2003 from 15 to 30. A choice that was cut before stays cut. We read the migration and did not run it. By the coordinator's report its tests ran on a real MariaDB: with the tables of BC 9 passed; with those of Ontario 3 passed, and the other 6 do not apply, because the table does not exist there. By the author's report the 17 tests of the pages passed; 11 of them fail with the pages before.
* On the paper of 2007 “Forceps Trial and C-section” stood on the weeks of pregnancy, and on that of 2012 the same words were sent to the added page. This was seen in a running CARLOS. With commit 105320f7a1e the type of birth has the width of its own column and up to three lines on both sheets. On 2012 the hours of labour, the weeks and the complications moved by up to seven points, so that “40+1” no longer reaches the type of birth. For the tests and the pictures see COR-171.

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

### COR-184 · Age beside earlier measurements

* `demographicMeasurementModal.jsp`, function `displayDemographicMeasurements`: OSCAR 19 79–110, original CARLOS 201–243. The lines that calculate the age are the same in OSCAR Pro. The years are `dateObserved.getFullYear() - demographicDob.getFullYear()`; the months are counted with a fixed list of 31, 28, 31 … days from January on, and a month that has begun counts.
* The window is used by the BC antenatal record 2020, Rourke 2017 and, in original CARLOS and OSCAR Pro, Rourke 2020. OSCAR 19 has no Rourke 2020.
* Source: The date of birth and the day of the reading, which stand on the same page.
* How it was checked: We ran the lines of the original in node with the time of Toronto:

| Born | Measured | The original says | Completed |
| --- | --- | --- | --- |
| 1995-12-31 | 2026-11-02 | 31 years old | 30 years |
| 1995-01-01 | 2026-11-02 | 32 years old | 31 years |
| 2025-12-30 | 2027-01-02 | 2 years old | 1 year |
| 2026-01-10 | 2026-07-15 | 7 months old | 6 months |
| 2026-01-10 | 2026-02-15 | 2 months old | 36 days, that is 1 month |
| 2026-01-10 | 2026-04-10 | 3 months old | 3 months, which is right |

* New form: package commit 00c3a95. The test “keeps a measurement in the chart with the day of the observation, and shows the earlier ones with their age” passed when we ran it in Node.

### COR-11 · Vascular tracker (`vascular-tracker`): waist, hip, waist/hip, heart rate, height and weight

* No date control for the six: OSCAR 19 `formVTForm.jsp` 1124, 1161, 1182, 1207, 1225, 1247; OSCAR Pro 1125, 1162, 1183, 1208, 1226, 1248; original CARLOS 1292, 1322, 1347, 1385, 1411, 1438. Blood pressure has one (1103, 1104, 1268).
* A missing date becomes today: OSCAR 19 and OSCAR Pro `FrmFormAction.java` 208–214, original CARLOS `FrmFormController.java` 322–327. Filed only on “exit”. Same value, date and comment are not filed twice: OSCAR 19 378–412, original CARLOS 585–621.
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
* An answer that the scale does not have: package commit 0fa889b, not published yet. The sentence is “EPDS: a recorded answer or total is not possible on this scale.”, the same for the TWEAK, on the page and on paper. Test in `antenatal-suite.cjs`: “marks a recorded answer that the scale does not have beside the total, on the page and on paper, and does not call the question unanswered (COR-128)”. We read the change and the test; for the run see COR-105.

### COR-189 · Totals that do not agree with their answers

* The box of the total is an open text box: `formCESD.jsp` 615 (OSCAR 19) and 642 (original CARLOS), `formcaregiver.jsp` 481 and 556, `formmmse.jsp` 272 and 292, `formbcnewbornpg1.jsp` 732–742 and 780–790, `formBCNewBorn2008pg1.jsp` 660–662 and from 765.
* The CES-D is counted by the button “Calculate Score” (`calScore`, OSCAR 19 611, OSCAR Pro 612, original CARLOS 638). The caregiver questionnaire counts at each tick, and the total can be typed over afterwards. The pages of the other three have no calculation for these totals.
* Source: The answers and the total stand in the same record.
* How it was checked: Lines opened, not run. The package of the CES-D has a test that a typed total is saved although it differs from the answers, as in the original (`cesd.test.js`, read).
* The Edinburgh scale and the TWEAK of the antenatal records 2007 and 2012 have this sign with COR-128. Scores whose answers are not in the same form cannot be compared, for example the T-ACE of the antenatal record 2003. The body mass index and the eGFR do not get the sign.
* The score for relaxation of the self-management form (`self-management`, `formselfmanagement.jsp` 681 and 712) can be typed too, but gets no sign. Its page allows the code 0, or takes a line as “times per week”, so a right total can differ from what the visible answers give.
* New form: package commits 5ef3f95 and 5d85ac0. We ran the test `totals.test.js` in Node: for each of the nine totals nothing is said when it agrees or when an answer is missing, another total is named, and the saved record stays as it is. 28 of 28 passed. In the MMSE “Serial 7s” and “WORLD” count once, as on the sheet. A second reviewer looked at the paper of both newborn records.

### COR-103 · BC antenatal record 2003, 2007 and 2012: change of units

* `wtEnglish2Metric`: OSCAR 19 `formbcarpg2.jsp` 197, `formbcar2007pg1.jsp` 213, `formbcar2012pg1.jsp` 176, and on other pages; `htEnglish2Metric`: 209, 227 and 190; `convertWeightUnits`: `formbcar2007pg1.jsp` 346, `formbcar2012pg1.jsp` 304. Original CARLOS: 267, 301 and 255; 280, 316 and 268; 441 and 392. OSCAR Pro: 199, 215 and 177; 211, 229 and 191; 348 and 305.
* The check for a number stands in the height function, but it is switched off as a comment (OSCAR 19 `formbcarpg2.jsp` 221).
* Source: An empty box is not a weight of 0, and “NaN” is no measurement.
* How it was checked: The functions of the three programs were run in node with a stand-in page and gave the same results. Empty weight: “Are you sure you want to change  pounds to 0kg?”, then 0. Height 5'x: “NaN” after the same kind of question. Birth weight, change of unit: empty gives 0.000 and “about 3” gives NaN, both without a question.
* New form, height: blanks around the feet and the inches are taken, as before. An empty box and a height without a mark for feet are left alone without a message, as before (OSCAR 19 `formbcarpg2.jsp` 209–228). Package commit 5d85ac0, not in a published form package yet. We ran the tests of the three forms in Node, 206 of 206 passed.

### COR-15 · BC labour and birth summary, both editions: time from rupture of membranes to birth

* `calcRup`: OSCAR 19 `formbcbirthsummo.jsp` 402–411 and `formbcbirthsummo2008.jsp` 454–463; original CARLOS 429–438 and 487–496; OSCAR Pro 404–413 and 456–465.
* Source: Usual way to write hours and minutes; the form's own clock times have two digits.
* How it was checked: Lines opened in all three; replayed in node: 5:3.

### COR-16 · BC newborn record 2008, page 1: delivery type

* `getProperty("Section4DeliveryType", "Vacuum and Forceps").equals("")` has the two texts swapped: OSCAR 19 `formBCNewBorn2008pg1.jsp` 747, OSCAR Pro 749, original CARLOS 937. `Misc.getString` turns an empty column into an empty text (OSCAR 19 506–507), so the condition is true for every saved record without an answer.
* A new form is right, because the answer does not exist yet. The value is printed (`bcNB2008PrintCfgPg1.txt` 83).
* Source: The six other choices of the same list are written correctly.
* How it was checked: Lines opened in all three. The gap search tried the two cases in a small static page in Chrome. On paper, 22 December 2026, with a made-up patient: the record had no type of delivery, and OSCAR 19 (Stable 2026 build 5040) and original CARLOS both printed “Vacuum and Forceps”. The new form printed nothing there. We compared the stored rows with the three papers. The other direction, a real “Vacuum and Forceps” that opens blank, was not tried in the programs.
* A stored type that is not in the list of the form, for example from another program: the original page opens it empty, and the next save of page 1 removes it (read). The new form shows it as “Stored: …” and keeps it until somebody chooses another one. We opened such a record in Node with the form package (state 5995c98): the text was kept, and nothing counted as changed. The words on the screen were read in the source, not looked at. The correction of the original page does not change this.
* Original page of CARLOS: corrected in this pull request with commit 1d2b8544bbd. The page selects exactly the stored type, or the empty line. By its author's report the 17 tests of the pages passed; 11 of them fail with the pages before.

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
* The numbers for OSCAR 19 come from the database files of its source. The installer of build 5040 makes longer columns for four of these forms in BC: `bc-newborn`, `bc-newborn-2008`, `intake-information` and `internet-access`. There a text is cut only behind 255 bytes or more. Migration `V1.0.59.112`, in this pull request now, gives these columns in CARLOS at least the same room; the numbers for CARLOS in this section are from before it. A text that was cut stays as it is. See D60 of the differences register. The runs above were made in Ontario, where the installer has the same lengths as the source.

### COR-100 · WorkSafeBC report (`bc-wcb`): empty date of injury

* A new report without a date of injury gets the date of the day when it is saved, `BillingmasterDAO.java`, `save(WCB)`: OSCAR 19 111–116, OSCAR Pro 113–114, original CARLOS 283–288 (there only for a new report). The column does not take an empty date, OSCAR 19 `oscarinit_bc.sql` 4356. (Its default is 0000-00-00 there and in CARLOS. In the database that the OSCAR 19 package installs it is 2000-01-01, `OscarBC19.sql` 17397, also for the date of birth, 17361, and the date of service, 17377. By our reading the program does not use the default, because it always sends a date.)
* The date goes into the claim, `WCBTeleplanSubmission.java`: OSCAR 19 333, original CARLOS 319.
* Source: The program contradicts itself. It has a message for this case, “Please enter a date of injury”, and two checks that would show it: OSCAR 19 `WCBForm.java` 996–997 and `WCB.java` 623–624, 775 and 874. The first check is never called. The others belong to the billing pages and see the report only after the date was filled in.
* How it was checked: Lines opened; the original programs were not run. New behaviour: package commit d14fa3f, three tests that begin with “COR-100:”. The form asks for both dates and suggests none. An old report without a valid date opens, says so and is not changed. A refused save keeps what was typed. The builder ran them with the other tests of the two forms in a browser, with a stand-in for the server: 58 of 58 passed. It was not run with a server or a database, and the two forms are not in a delivered version yet.

### COR-101 · Removed measurements that come back

* Before the form files a reading, it looks for an equal one, `write2MeasurementTable`: OSCAR 19 and OSCAR Pro `FrmFormAction.java` 376–411 (compared by a script, the same text), original CARLOS `FrmFormController.java` 585–619. It looks only in the table of the measurements. A removed reading is moved to another table, `measurementsDeleted`: OSCAR 19 `EctDeleteDataAction.java` 73–74, OSCAR Pro 76–77, original CARLOS `EctDeleteDataController.java` 131–132. So it is not found, and the reading is filed again.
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

### COR-192 · Rh immune globulin: an older form and the pregnancy that is open now

* The page takes the first open pregnancy of the patient from the work list, whatever pregnancy the saved form belongs to, and puts its number into the form: OSCAR 19 `formRhImmuneGlobulin.jsp` 239–242 and 267, OSCAR Pro 270. The save writes state and due date to this pregnancy and stores its number with the form: `FrmFormRHPreventionAction.java` 134–145 and 167–173, in both programs.
* Original CARLOS does the same when the form is opened from the chart: page 246–249 and 286, `FrmFormRHPreventionController.java` 157–185 and 194. Opened from the work list, it takes the pregnancy that was chosen there.
* Source: The record contradicts itself: after such a save two versions of the same form name two pregnancies, although only a comment was corrected. Each save stores a new version with the number that the page had.
* New form: a saved form is asked about when it has no number of a pregnancy, or the number of another one, also of a closed one. The question names both due dates. When the due date was changed in this window, it also says that a yes changes the date on the work list. Every other way to save the form asks too, before it saves the form alone. Package commits 3d4c684 and 2b3ad5f, not in a published form package yet.
* How it was checked: Lines opened in all three, not run. New form: read in the package (`layout.json`, `behaviour.json`, command `saveRecord`). We ran the tests of this form in Node with stand-ins for the server: 48 of 48 passed. No server, no database. This was before the next point.
* Changed later (package commit b578e32, not published): a “Yes” puts the number and the state of the open pregnancy into the form, so it holds for every way to save. When somebody has closed that pregnancy in the meantime, the save is refused. A save after a pregnancy was closed does not carry its state into the row of the next one. We read this change and did not run it. Its author tried it in a browser, and with the services of the engine on a database in memory; it had not been run with a real server or MariaDB then.
* The version before it (2b3ad5f, never published) was wrong: the server refused every save that opens a pregnancy. Our 48 tests did not show this, because stand-ins answered in the place of the server.
* Run on a real server on 22 December 2026, for Ontario, with MariaDB and a made-up patient (state a64546f of the packages, engine 5ee8415598b). We read the rows that were stored and looked at two pictures. A save opened a pregnancy on the work list, closed it, and the next save opened another one without carrying over the state of the first. An older form was asked about; after a “Yes” it got the number of the open pregnancy, and after a “No” only the form was saved and the work list stayed as it was. Two saves after a “Yes” were refused, and nothing was stored: one because another window had saved the form, the other because the pregnancy had been closed on the work list in the meantime. British Columbia is still to be run. In the picture of the question the first answer, “Yes”, has the focus. By the source the Enter key then takes it (`commands.js`, `choose`), so somebody who presses Enter twice says “Yes” without reading. It was the same with every question of this kind in the new forms.
* The focus of a question is corrected with engine commit 80c9044356c, in this pull request now: the question itself has the focus, a key that is held answers nothing, the Tab key leads to the answers, and Escape means not to go on. We read the lines (`dialogs.js`). Its author ran the browser tests for it and the page tests (378 of 378), opened all 61 forms, and tried 75 commands that ask something in 20 packages; before that he had shown the fault on a server with this form. The whole browser suite in one run, the tests with a database and a real server were not run with the correction.

### COR-187 · Rh immune globulin: due date on the work list

* OSCAR 19 `FrmFormRHPreventionAction.java` 129–131 and 141–145 with `WorkFlowState.java` 74–81: `edd` of the page is written at each save, also an empty one. The file of OSCAR Pro is the same except one line about the address of the computer. Original CARLOS `FrmFormRHPreventionController.java` 177 and 185.
* The page counts the weeks from the date of the work list: OSCAR 19 `formRhImmuneGlobulin.jsp` 248.
* Source: Nobody changed the due date, and the newer date is on the work list.
* How it was checked: Lines opened, not run. New form: read in the package (`behaviour.json`, effects `keepDueDate` and `changeDueDate`): the date goes to the work list only when it was changed on the page.
* The sentence about the two dates is in package commit 3d4c684, not in a published form package yet. We read it there (`layout.json`).

### COR-105 · INR record: an INR without a date is replaced

* The page takes a row as free when its date has not ten characters, and writes the date and the INR of the new result into it: OSCAR 19 `formbcinr.jsp` 578–597, OSCAR Pro 580–599, original CARLOS 590–608. It does not look at the INR of the row. This is done only for a sheet that was saved before (`formId!=0`).
* Source: The form contradicts itself: a row with an INR is not empty.
* How it was checked: Lines opened in all three. Not run in the original programs.
* Rows that say something about another result: package commit e3ab29b, not published yet. The original programs use such a row too, because they look only at its date. The clinician can still fill the row by hand. Tests in `bc-inr.test.js`: “never puts a new result into a row that already says what the patient was told, when to come again or what was billed, where the page did (COR-105)” and, for a stored date that is no date, “takes no result by itself into a sheet with a stored date that is no date, and names every result; never parts a result from its own date”. We read the change and the first test. By the author's report both passed.
* That run, for this row and for COR-128 and COR-138: the whole suite of the packages at commit ce4d724, 3182 tests passed, none failed, 114 were left out. It works with the package and the program of the page, without a server and a database. Nothing of this was printed or tried in a running CARLOS.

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
* The corrected result is still offered like a final one, with its note. With COR-199 the final result of the same time is no longer offered beside it.

### COR-134 · BC antenatal record 2007 and 2012: Edinburgh scale that fills itself with 0

* A browser sends nothing for a question without an answer. So the first save stores the ten answers as empty (NULL). The box of the total is sent as an empty text, and the database makes 0 of it in the column `ar2_EPDSscore int(5)`. The same happens to `ar2_tweakT int(2)`, the number of drinks.
* Every later save, of any page, begins with a copy of the last row. It reads an empty answer as an empty text and writes this text into the column `ar2_EPDS1` to `ar2_EPDS10 int(1)`. The database makes 0 of it. Copy: OSCAR 19 `FrmAction.java` 174–201, OSCAR Pro 198–226 and 248–255, original CARLOS `FrmController.java` 272–298. Reading and writing: `FrmRecordHelp.java`, OSCAR 19 78 and 200–203, OSCAR Pro 102 and 273–276, original CARLOS 143 and 376–379.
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
* Original page of CARLOS: corrected in this pull request with commit 924dbddbbd4. The ten answers, the total and the number of drinks stay without a value when they are empty, at every save of every page, in both editions. A chosen 0 stays 0, and a strict database takes the save now. **A 0 that is already stored is not changed, and nobody can tell it from a chosen one.** Limit: a text in the box for the number of drinks that is no number still becomes 0 on a database that is not strict; the new form refuses such a text. The page does not mark old zeros, as the new form does. By its author's report the test with a real save (`OriginalBcFormSaveIntegrationTest`) passed 33 of 33 on H2 and on MariaDB, with an empty and with a strict `sql_mode`; that was on the branch of the author, before it was merged. With the program before, 28 of 33 fail on H2, and 27 and 28 on MariaDB. In the state of the pull request it ran on H2 only.

### COR-166 · Rourke 2017 in original CARLOS: stored ticks that are not shown and get lost

* The page asks for the record with a whole number: `FrmRourke2017Record.java` 107, `rourke2017Dao.find(existingID)`. `AbstractDaoImpl.java` has two functions of this name, for an object (419) and for a whole number (424). `Rourke2017Dao.java` reads the ticks from `form_boolean_value` only in its own `find(Object)` (57–69). So the page gets the row of `formRourke2017` without any tick. Line 206 asks in the same way, for the growth chart, which uses no ticks. The PDF is made from the same reading (425–429).
* The page then sets “Not Discussed” at every question where it sees no answer: `formrourke2017complete.jsp` 502–553, called when the page opens. A save writes only what the page sends (`createBooleanValueMapFromFormProperties`, `FormRourke2017.java` 1933). The automatic save starts after a key or a change in the form (`forms-timed-autosave.js`).
* OSCAR 19 and OSCAR Pro have only the function for an object (`AbstractDao.java` 112 and 172), so the same line reads the ticks there. `Rourke2020Dao.java` of CARLOS has the function for a whole number (63).
* Which versions have the fault: all 24 published pre-releases, 2026.08.0-alpha1 to beta10 (read by a second reviewer), and the state d09ece3da that was run (read by us). By the source a visit that came from OSCAR 19 is concerned too, because its ticks are in the same table; that was not run. Which have the correction: `main` since 19 December 2026 (f335a459eea, #7368), `release/2026.08` since 22 December 2026 (#7462, read in b6c38a0af1c: `Rourke2017Dao.java` 62–63 has the function for a whole number), the pre-release 2026.08.0-beta11 (tag 536d595425e, read), published on 22 December 2026, and this pull request (ad03032a85f). It is the only published version that has it. The differences register has it as A05.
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
* Beside this, no correction: when “Other” is chosen as the provider and no name is typed, the injection is stored without a name, as in the original. The new form says so beside the box and again after saving, and tells how to add the name. Package commit 3d4c684. It needs a part of the server that is in this pull request now (engine commit c29e1d73103).

### COR-156 · Rh immune globulin: words of the reason

* Original CARLOS writes the translated words into the value, `addRhInjection.jsp` 302–317. The English words differ from OSCAR 19 too: “Antepartum” for “Antepartum (28 weeks)”, `oscarResources_en.properties` 12464; French 12779–12784. OSCAR 19 has fixed words, 289–305.
* Source: OSCAR 19, and the stored rows: the same reason under several names.
* How it was checked: Lines opened, not run. New form: the nine stored words are those of the page of OSCAR 19, read in the package.

### COR-136 · Rh immune globulin: injections that were not given

* `RhInjectionDisplay.jsp` asks only whether the state is “1”, refused. Everything else gets “Given By” and a name: OSCAR 19 59–68, OSCAR Pro 60–68, original CARLOS 100–107. The chart has four states, `PreventionData.java`, OSCAR 19 313: 0 given, 1 refused, 2 ineligible, 3 completed externally.
* Source: The program contradicts itself. The entry in the chart says “Ineligible” or “Completed externally”.
* How it was checked: Lines opened in all three. New behaviour: package commit 656e412, test “COR-136: that were not given are never called given (G42)”. The builder ran it with the other tests of the two forms in a browser, with a stand-in for the server: 58 of 58 passed. It was not run with a server or a database, and the two forms are not in a delivered version yet.
* Original page of CARLOS: `formRhImmuneGlobulin.jsp` 649 loads this list beside the form. It is not changed here; the owner wants it looked at separately (23 December 2026, by the coordinator's report), issue 7476. A correction with a test was drafted for this pull request and taken out again. It can be the starting point there.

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
* Both boxes just ticked: package commit 5aaede3, not published yet. The save is refused with “PSA: choose only “Uninsured test” or “Insured test”. The order is not saved with both.”, and in the same way for vitamin D. OSCAR 19 and CARLOS until now saved such an order; the original pages refuse it with commit e9f31e495dd of this pull request. Tests in `requisition.cjs`: “PSA: both ticks that were just made are not saved, and the page says which test it is”, and the same for “Vitamin D”. We read the change and the tests; for the run see COR-105.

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

* `DMCheck` in `formVTForm.jsp` runs when the page opens and switches the boxes off: OSCAR 19 525–554, OSCAR Pro from 526, original CARLOS 597–625. A browser does not send a box that is switched off, so the new row has no value: OSCAR 19 `FrmFormAction.java` 239, original CARLOS `FrmFormController.java` 350.
* In OSCAR 19 and OSCAR Pro the script stops at the first box of the eye examination, because `iExValue` is not on the page (OSCAR 19 512). So the foot examination is switched off there, but not the eyes, HbA1c and counselling. Original CARLOS has the missing box and switches off all four.
* Source: The form contradicts itself. The older version has the result, and nobody took it away.
* How it was checked: Lines opened in all three. A second reviewer ran original CARLOS (d09ece3da, BC): without the ticks for diabetes and peripheral vascular disease the next version had lost the foot and eye examinations, HbA1c and diabetes counselling, with their dates and comments. Nothing else was lost. He reports this fault for OSCAR 19 too (BC, 11 visits). OSCAR Pro was not run. New behaviour: Package commits bdc8ded and 268a2ff. We ran `vascular-tracker.test.js` in Node without a browser, 85 of 85 passed. For this row: “results that are stored without a diagnosis stay through another edit, no day is filled in and nothing is filed” and “a tick set again in the same window brings the answers back, typed ones too”.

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
* How it was checked: Lines opened in all three. A second reviewer ran OSCAR 19 (BC, 11 visits, with the list of measurement types completed): the date and the comment were stored in none. On his print from OSCAR 19 the eye examination has the day of the save and an empty comment; the print from original CARLOS has the typed date and the text. New behaviour: the package test “one date and one comment for smoking, feet and eyes, …” in `vascular-tracker.test.js`, run by us, passed (package commit 268a2ff).

### COR-141 · WorkSafeBC report: hidden parts of a saved report

* The line that would store the tick is switched off, `WCBForm.java`: OSCAR 19 and OSCAR Pro 183, original CARLOS 178. When the report is opened, the stored 0 is read back (OSCAR 19 252–253, original CARLOS 246–247), and `isformNeeded` in `formwcb.jsp` hides 23 rows (OSCAR 19 183–242 and 406, OSCAR Pro from 185 and 415, original CARLOS from 202 and 430). They appear when the report is opened from a bill whose service code needs the form.
* When the page opens without the tick, it also moves the code from the box for the extra service into the box for the WCB code, if that one is empty (`formwcb.jsp`, OSCAR 19 236–238, original CARLOS 255–257, called when the page opens, 430). A second reviewer ran this in OSCAR 19 (Stable 2026 build 5040) and in original CARLOS (1f6b9fb1c55): the tick was taken away and the service code 0 was saved. In both programs the row keeps the code in its own column, and the opened report shows it in the other box. We read the stored rows. In CARLOS a saved report opens for reading only, so this is not stored.
* The new form moves the code only when somebody takes the tick away, as the original does, and not when a saved report is opened. Read in the definition of the form; the test for COR-141 does not look at the two codes.
* A report that is saved in original CARLOS has its tick, `WcbFormController.java` 822. A report from OSCAR 19 keeps the 0.
* Source: The stored answers.
* How it was checked: Lines opened in all three. New behaviour: package commit d14fa3f, test “COR-141: never hides a part of a saved report, and says why the tick is missing”. The builder ran it with the other tests of the two forms in a browser, with a stand-in for the server: 58 of 58 passed. It was not run with a server or a database, and the two forms are not in a delivered version yet.

### COR-142 · WorkSafeBC report: telephone number

* `ViewWCBAction.java` 87–89 with `Misc.java` 112–132, `phoneNumber` and `areaCode`, in OSCAR 19 and OSCAR Pro. The parts go to WorkSafeBC with the claim: `WCBTeleplanSubmission.java` 216–217.
* Original CARLOS reads the number first, `WcbContactPhone.java`, and splits 1-250-555-0123 correctly. A number that it cannot read as a full one is still cut. Its own test expects 555 and 0123 for 555-0123.
* Source: The number in the chart.
* How it was checked: Lines opened. The two examples were worked out by hand, not run. New behaviour: package commit d14fa3f, test “COR-142: splits a telephone number of ten digits, and shows any other instead of cutting it”. The builder ran it with the other tests of the two forms in a browser, with a stand-in for the server: 58 of 58 passed. It was not run with a server or a database, and the two forms are not in a delivered version yet.
* The telephone number of the employer is not touched by this. It is typed, not split.
* A word or an extension beside the ten digits: before, both boxes stayed empty. They are filled since package commit 3d4c684, not in a published form package yet. Two numbers, a number of another country, or digits after a word that is no extension still leave the boxes empty, because a part of them could be the number of somebody else. What was not taken over stands beside the number since package commit 2b3ad5f, also a word such as “cell”; blanks, brackets and commas alone are not named. We ran the tests of this form in Node with stand-ins for the server: 33 of 33 passed.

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

### COR-202 · Two answers that exclude each other: patient satisfaction, treatment preference, internet access

* The check goes by the position of a box on the page, and the positions are wrong. Patient satisfaction: the list of positions is `null`, and only the boxes 1 to 4 are compared, which are hidden fields: `formSatisfactionScale.jsp`, OSCAR 19 77 and 89–90, OSCAR Pro 78 and 91, original CARLOS 85 and 98. Treatment preference: the check looks at the positions 7 to 9, but the three boxes are 6 to 8, so only “control group” with “no preference” was found: `formtreatmentpref.jsp`, OSCAR 19 78, OSCAR Pro 79, original CARLOS 83. Internet access: the last pair of the check is 12 and 13, the boxes are 16 and 17: `formInternetAccess.jsp`, OSCAR 19 77, OSCAR Pro 78, original CARLOS 83.
* Source: The page itself. Its message asks for one item for each question, and the other questions of the same forms are checked.
* How it was checked: Lines opened in all three programs, positions counted by a script. Internet access was run by a second reviewer in OSCAR 19 and in original CARLOS (d09ece3da and 1f6b9fb1c55), Ontario. “Yes” and “No” of the last question were ticked together and both were stored; we read the rows. No message came, only the usual question before a save. Opened again, original CARLOS shows both ticks. OSCAR 19 shows none, because of another fault (COR-153). The two other forms and OSCAR Pro were not run. Original pages: the lines of commit 7f0f434d3a3 read, not run.
* New forms until now: `satisfaction-scale` has no such check, `treatment-preference` checks “control group” with “no preference” only, and `internet-access` checks the first two questions (`behaviour.json`, read).
* The questions that are added: `believe1Y` with `believe1N`, `receive2Y` with `receive2N`, and `receiveOT3Y`, `receiveP3Y` and `receiveB3Y` (patient satisfaction); `treatmentGr`, `controlGr` and `eitherGr` (treatment preference); `infoY` with `infoN` (internet access).
* The rule for a saved record with two answers is a decision of the coordinator of 22 December 2026, and no correction of a fault. It holds for all 16 forms whose original pages have such a check. Nothing of a saved record is changed.
* New forms: package commits 970c2e6 (the rule) and 7f9bb8f (why a total is empty), not published yet. The sentence beside the total is there in five languages.
* Tests of the new forms: we ran `one-only.test.js` in Node without a server, 53 of 53 passed. A saved pair stays beside another change, then one answer is chosen; a new entry never gets two; a change that leaves two is refused with the words of the question; an emptied total names the question before the save. The three tests that look at the screen and at the printed page in a browser passed by the report of the author; we did not run them.
* Test with the real tables of Ontario and of BC, on MariaDB, run by the author with the packages of 7f9bb8f and the engine state 007c94b4aba (in this pull request now). We read the test (`KeptRecordsIntegrationTest`) and its two result files. For each of the 16 forms an old record with two answers to every such question was written into the table and opened. All 16 passed in both provinces, and none was refused. The page named every question with two answers. In ten forms an answer to another question was changed and saved, every column was compared, and both answers were still there. The other six have no other question, so there this was not tried: `falls-history`, `fdi-disability`, `fdi-function`, `home-fast`, `risk-assessment` and `treatment-preference`. Then the questions themselves were changed. Where a question has three or more answers and one was taken away, so that two were left, the save was refused and nothing was written. With one answer to each question every record was saved.

### COR-216 · SF-36, question 12: “prefer not to answer” together with an answer

* The check goes by the position of a box on the page. For question 12 it looks at the positions 204 to 208, the five answers from “Not at all” to “Very much”. The box “If you prefer not to answer it, please check this box” (`Q12aNotAns`) is number 203. List of positions: `formSF36.jsp` OSCAR 19 and OSCAR Pro 79, original CARLOS 87; `formSF36caregiver.jsp` 77, 78 and 85. The box: 1369, 1369 and 1504; caregiver 1367, 1368 and 1582.
* Source: The form itself. Its text says what the box means: no answer. And its own question before the save counts this box as the answer to question 12: `isFormCompleted(173, 208, 6, 0)` wants six ticks for the six questions 10, 11a to 11d and 12 (`formSF36.jsp` OSCAR 19 and OSCAR Pro 191, original CARLOS 199; caregiver 189, 190 and 197). With two ticks at question 12 this question does not come when another one is open.
* How it was checked: Lines opened in the three programs, positions counted by a script on all six pages. A second reviewer ran both forms in OSCAR 19 build 5040 and in original CARLOS (1f6b9fb1c55), BC, with both boxes ticked: both were stored as 1, and no message came but the usual question before a save. We read the four result files. Opened again, original CARLOS shows both ticks. OSCAR 19 shows none, because of another fault (COR-153). OSCAR Pro was not run.
* Original pages: commit 7f0f434d3a3 lets the check begin at box 203. By the same reviewer's report the page now refuses the two ticks; the run with one tick is in the result files (state 3540b99ee51), where it was stored and shown again. An old record with two ticks was not tried; what the table says about it is read in the source (`formScripts.js` 64–89 and 121–137).
* The same commit changes 81 to 80 at question 4d, twice in each page. This has no effect on any answer: number 81 is the box for comments, which has no tick.
* New forms: `behaviour.json` of both packages (8a8cb13, not published) has only the five answers in the group in which one choice takes the other away, and in the check before the save. The box “prefer not to answer” is not among them.

### COR-203 · Laboratory requisition 2010: incomplete date of birth on paper

* The print list gives the year a box of 30 points, month and day 14 points each, one line high, for letters of 12 points: `labReqPrintEncounterForm2010.txt` 32–34, the list that the page names (`formlabreq10.jsp` 148). `labReqPrint2010.txt` 27–29 has the same numbers; we found no page that names it. The lists have the same three lines in OSCAR 19, OSCAR Pro and original CARLOS.
* Original CARLOS prints with DejaVu Sans where the list says Helvetica (`PdfFonts.java` 90). There a year needs 30.5 points and two digits need 15.3. All digits of this typeface have the same width, so no date fits. In Helvetica they need 26.7 and 13.3 points. These widths are calculated, those of DejaVu Sans from the typeface file that CARLOS brings along.
* What has no room in the line goes to a second line. The box has none, and the print program leaves it out without a message (`FrmPDFServlet.java` 665–681). This is the cause of COR-174. It has a number of its own, because the identity of the patient is on the paper of a laboratory.
* Source: The program contradicts itself: the record and the screen have the whole date, and the boxes of the paper are marked “yyyy”, “mm” and “dd”.
* How it was checked: a second reviewer saved and printed the form with a made-up patient in original CARLOS (d09ece3da) and in OSCAR 19 (Stable 2026 build 5040), both Ontario. We read the stored rows, the text of the PDF files and the picture of the paper. Both records hold 1992-03-14 and the parts “1992”, “03” and “14”. The paper of CARLOS has “199”, “0” and “1”, the paper of OSCAR 19 has “1992”, “03” and “14”.
* A second run, by the report of the author of the correction: 1984-12-28 was printed as 198, 1 and 2. It used the print program of this pull request before the correction, without a server.
* A third run, by a second reviewer, in OSCAR 19 and in original CARLOS (1f6b9fb1c55, the release line of 22 December 2026), with patients born on 1984-12-28 and on 1992-03-14. We read the text of the papers and looked at the picture. The requisition 2010 of CARLOS has “198”, “1”, “2” and “199”, “0”, “1”; that of OSCAR 19 has both dates whole. The requisition 2007 has both dates whole in both programs.
* Which versions: we read the print program, the file of the typefaces and the print list on GitHub in 2026.08.0-alpha19 and alpha20 and in beta2, 3, 5, 6, 7, 8, 10 and 11. All have this typeface and these boxes. Alpha1, 2, 5, 8, 10, 12 and 14 to 18 print with Helvetica, so by the source their paper has the whole date; not run. Beta11 was not run either, but its print program, typefaces and lists are the same files as in d09ece3da.
* Other places: a script went through all print lists of the original forms and looked at the boxes for a date, a health number, a telephone number or a postal code, with a text of usual length. Only these boxes for the date of birth are too narrow. The two older laboratory requisitions have places without a limit; the papers of both in original CARLOS have the whole date (seen). For names, addresses and other texts see COR-174.
* New form: the places are as wide as in the list, but the letters get smaller, down to 6 points (`reports.json` of `lab-req-2010`). The text of a paper that was made with the new print program has “1992”, “03” and “14”.
* Original page of CARLOS: corrected with commit 968f858f8ee, together with COR-171 and COR-174. An answer that does not fit is set in smaller letters. A second reader took the correction out again, and all six cases of the test failed (by the report). The author's tests ask for every digit of the three boxes; we read them and did not run them.
* The corrected original page in a running CARLOS for Ontario, by the report of a tester, with two made-up patients born on 1992-03-14 and 1984-12-28. The form was printed from the new page, after the first save and after the second one. On all six papers the date is whole, and it is whole on the screen and in the record. All 16 checks passed. We read the list of results and looked at the picture of one paper: “1992”, “03” and “14” stand in their boxes.

### COR-209 · Laboratory requisitions without a date of birth in the chart

* The program makes one text of year, month and day. When a part is missing, this text is empty. The page cuts it at the two strokes and takes the second part, which is not there: original CARLOS `formlabreq10.jsp` 130 and 409, `formlabreq07.jsp` 117 and 330, `formlabreq.jsp` 99 and 312; OSCAR 19 133 and 412, 118 and 324, 91 and 304; OSCAR Pro 150 and 569, 124 and 330, 93 and 306. Lines opened in all three. The replacement for a missing date (“ / / ”) is there, but it is used only when there is no text at all, not when the text is empty.
* The chart may have empty parts: the three columns take an empty value, and so does `birthDate` of the three requisitions (looked up in the database of original CARLOS for Ontario).
* A second reviewer ran it in the browser, with made-up patients, in original CARLOS (1f6b9fb1c55, Ontario) and in OSCAR 19 Stable 2026 build 5040. We read the result files. All three editions gave the same in both programs:

| State | Result |
| --- | --- |
| new, complete date in the chart | opens |
| new, day empty | error 500 |
| new, year, month and day empty | error 500 |
| new, the three without any value (NULL) | error 500 |
| saved with a date, the chart emptied later | opens |
| saved, `birthDate` without a value | error 500 |

* The oldest edition stops earlier in OSCAR 19 when a part is an empty text: already while it reads the chart (`FrmLabReqRecord.java` 59). The user sees the same error.
* OSCAR Pro was not run.
* Source: The page itself has a replacement for a missing date, so it was meant to open without one.
* New form: the sentence is that of COR-147. It stands in the published packages, with the parts of the date (`behaviour.json`, read). We ran the later packages: `birth-date.test.js` in Node (29 of 29 passed). We also opened each of the three forms in Node with a new order without a day and with a saved order without a date: all of them open, with the date empty. No browser and no server was used.
* A date that is complete but does not exist, for example 31 February, is another matter: see COR-147.
* Original pages of CARLOS: corrected with commits 3a60471c0c7 and 342edd17606. The page fills year, month and day only from a complete date; otherwise the three stay empty and the warning stands above the form (`birthDateParts` in `LegacyLabOrder.java`). For a new requisition only a day of the calendar counts as a date (`birthDate` there). Before, a chart with 00 as month or day gave another date without a word: 1980/00/21 became 1979/12/21, by the coordinator's report. That is the fault of COR-147. A word such as “--” ended in the error page. A saved requisition can still hold a date that was made in this way; it is shown as it was saved. An incomplete text that the record already holds stays in the record. We read the change. For the tests see COR-207. They open all three editions with and without a complete date.
* **Tried in a running CARLOS** (3540b99ee51, Ontario, 23 December 2026) by a second reviewer, with a made-up patient. We read the result file. Seven charts without a real date: all parts empty, all without a value (NULL), only the year, no day, month 00, day 00, and “--” for month and day. Each was tried in all three editions, 21 trials. Each time the page opened with the warning and an empty date, saved, stored no date, opened again and made a PDF. We compared the words of these papers with that of a complete date: only the date itself is missing (and the number of the order is another one). The paper has no warning; its boxes for the date are empty. With a complete date the three editions show and print it, without the warning.
* New forms: since package commit 8a8cb13, not published yet, a test opens each of the three with neither the chart nor the record having a date of birth, new and saved. We read the test; by its author's report it passed at once.

### COR-212 · Mental Health Act Form 14 and Form 42 without a date of birth in the chart

* Both record classes make one text of year, month and day (`FrmMentalHealthForm14Record.java` and `FrmMentalHealthForm42Record.java`, `clientDOB`: original CARLOS 51 and 57, OSCAR 19 and OSCAR Pro 47 and 53). When a part is missing, the text is empty, or already the making of it stops the program. The page cuts the text at the two strokes and takes the second part, which is not there: `formMentalHealthForm14.jsp` original CARLOS 102 and 307, OSCAR 19 93 and 297, OSCAR Pro 94 and 298; `formMentalHealthForm42.jsp` 101 and 309, 94 and 301, 95 and 302.
* A second reviewer ran both forms in the browser, with a made-up patient, in original CARLOS (1f6b9fb1c55, BC). We read the result file. No date (empty or NULL), only the year, and a missing day: error 500 each time, for both forms. It was the same in both provinces with the state of this pull request (3540b99ee51), which does not change this. A complete date opens. Month 00 opens too, with 21 December 1979 for 1980/00/21; Form 14 stores that date and shows it again (question Q-83). OSCAR 19 and OSCAR Pro were not run.
* Form 42 does not show the date. It only hands it on in three hidden boxes, and nothing reads them.
* Form 1 has the same lines, but no text with this name at all, so the replacement for a missing date is used and the page opens.
* Source: the page itself has a replacement for a missing date, so it was meant to open without one.
* How it was checked: Run as above, and lines opened. New forms: Form 14 has the sentence of COR-147 (`behaviour.json`), and `birth-date.test.js` covers it. Form 42 has no question or text about the birth date. Since package commit 8a8cb13, not published yet, that test opens both forms without a date of birth, new and saved (read; it passed by its author's report).
* Original pages of CARLOS: not corrected. The owner has been asked (23 December 2026), see Q-83.

### COR-204 · WorkSafeBC report: characters that arrive as “?”

* The claim program changes every character below 32 or above 126 into “?” (`replaceExtendedAskiiValues`) before it writes a note of the claim: `WCBTeleplanSubmission.java`, OSCAR 19 and OSCAR Pro 179–187 and 255, original CARLOS 169–181 and 249–253. The first note holds `w_ftreatment`, `w_diagnosis`, `w_address`, `w_city`, `w_postal`, `w_empname`, `w_opaddress` and `w_opcity` (original CARLOS 185–213), the others `w_problem`, `w_capreason` and `w_clinicinfo` (222–239).
* The page looks for such characters in `w_problem`, `w_diagnosis`, `w_clinicinfo` and `w_capreason` only, and refuses the save: `formwcb.jsp`, OSCAR 19 375–384, OSCAR Pro 384–393, original CARLOS 406–415. We found no check of the other seven texts on the page.
* Source: The page contradicts itself: it refuses such a character in four texts of the claim and lets it pass in seven others that go through the same function.
* How it was checked: Lines opened in all three programs. A second reviewer then made the notes of the claim with the claim program of this pull request (3540b99ee51), from two made-up reports that were saved on the original page with é in these seven texts. We read the output: a “?” stands in each of the seven places. The row has the é. OSCAR 19 and OSCAR Pro were not run. No claim was sent, and we did not look at what WorkSafeBC does with it.
* New form: package commit 68c6675, not published yet. A question before the save names the box, as long as the form is needed for the claim, and a notice beside the box names the character. Read in the source. By the result file of the author all 35 tests of `bc-wcb.test.js` passed, with a browser (package commits ba45367 and d9f6344, engine state 007c94b4aba, which is in this pull request now); we did not run them.
* Run through the claim program, by the author; we read the test (`ClaimTextsIntegrationTest`) and its result, 4 of 4 passed. The engine saves a made-up report in the real table `wcb` of BC, and the unchanged claim program of CARLOS writes its nine lines from that row. The four texts of the original check refuse é, a curved apostrophe, an en dash and a tab, and nothing is stored. The other seven name an é before the save. Without such a character no line of the claim has a “?”. The claim of a report that was saved with an é in spite of the question was not looked at.
* Line breaks are another matter: see COR-207.

### COR-207 · WorkSafeBC report: line breaks in the texts of the claim

* OSCAR 19 and OSCAR Pro replace each line break with a blank when the page hands the answers over (`Misc.stripLineBreaks` in `WCBForm.java` 591, 603, 627, 711 and 735). Original CARLOS has the same calls (583, 595, 619, 703 and 727), but its page is saved by another class, `WcbFormController.java`, whose own fields take the texts as they come (471, 480, 498, 561 and 579) and go into the report like that (794–806).
* The page counts on the blank: `formwcb.jsp`, original CARLOS 154, “Let new lines pass. They will be removed anyway”. The same words are in OSCAR 19 (133) and OSCAR Pro (135). Five texts have the call, but only three have a box of several lines: `w_problem`, `w_clinicinfo` and `w_capreason`.
* The claim program writes “?” for every character below 32 (`WCBTeleplanSubmission.java`, original CARLOS 169–181), and a line break of the browser has two of them. Each text has a fixed length in the claim, 160 and 240 characters and two times 400. A text of full length with line breaks would therefore also lose its last letters.
* Source: The program contradicts itself: the page says that line breaks will be removed. OSCAR 19 removes them.
* How it was checked: a second reviewer saved a made-up report with one line break in each of the three texts. OSCAR 19 (Stable 2026 build 5040) stored a blank, original CARLOS (1f6b9fb1c55) stored the line break, as two characters. We read both stored rows and opened the lines in all three programs. OSCAR Pro was read only.
* The effect on the claim was then run, by the report of the same reviewer: the unchanged claim program of original CARLOS (1f6b9fb1c55) made the notes of the claim from this stored report. Each line break became “??”: in note 2 of the claim for “Prior/Other Problems” and “Restrictions”, in note 3 for “Clinical Information”. Each note kept its fixed length of 426 bytes. Nothing was written into a file or sent. We read the stored report again and the small program that did this, but not its output. The claim program of OSCAR 19 was not run, and nobody looked at what WorkSafeBC does with the signs.
* Which versions: we read the class that saves the report on GitHub in 2026.08.0-alpha1, 10, 15, 19 and 20 and in beta2, 5, 8, 10 and 11. None of them removes the line breaks. Not run.
* New form: it had the same fault, which stands under the faults of the pull request itself too. Corrected with package commit ba45367, not published yet. It needs the engine from 813a72d663d on, which is in this pull request now. By the author's result file, the test `ClaimTextsIntegrationTest` saved the three texts with line breaks of all kinds: the row has one blank for each, a line break counts as one character, also in a text of full length, and the claim has every word and no “?”.
* Original page of CARLOS: corrected with commits 5aa05d4147a and ca826c38c26. The save puts a blank in the place of each line break, in the same five texts as OSCAR 19. The claim program does the same with the three long texts, so a report that is stored with line breaks gives a claim without “??”. The claim program does it for the diagnosis and the first treatment as well. “Clinical Information” goes into the claim in two parts, and both are counted after that; so is the limit of 800 characters above which a claim is refused (`TeleplanFileWriter.java`). The page for correcting a claim stored line breaks too, also in the diagnosis; it stores blanks now (`TeleplanCorrectionWcbController.java`). Nothing that is stored is changed by it. We read the change. By the coordinator's report 258 tests in eight classes ran for COR-207 and COR-209 together. 253 passed at once. The other five stopped because of a mistake in the made-up clinic of the test, and passed when that was corrected. With the old code 19 of 227 fail, two of them only because of the same mistake; one class cannot be built against the old code and was left out there. A second reader looked at the first version of both corrections and found what the second commit corrects.
* **Tried in a running CARLOS** (3540b99ee51, BC, 23 December 2026) by a second reviewer, with made-up reports. We read the result files. On the page of the report, “Prior/Other Problems” and “Clinical Information” got three line breaks each, two of them one after the other. On the page for correcting the claim, the diagnosis and “Restrictions” got them too. After both pages the stored row has one blank for each line break and no line break. “Restrictions” was not tried on the page of the report, where its box was not open.
* **The claim, by the same reviewer; we read the output:** the claim program of 3540b99ee51 made the four notes from six reports. Three had been saved on the page of original CARLOS, with a line break in each of the three texts. A fourth was a copy of one of them with more line breaks, also in the diagnosis, and with 426 characters in “Clinical Information”. Two were saved with the corrected pages. Each line break is one blank, no “?” stands for one, every note has 426 characters, and the long text goes on in the fourth note at the right letter. The “?” of the seven other texts are those of COR-204. No claim was sent.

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
* Total of the caregiver questionnaire: the page counts only when a “Yes” box is clicked, OSCAR 19 `formcaregiver.jsp` 133–146. When the ticks are not shown, nobody clicks one, and the old total stays. A second reviewer ran this in both programs, BC, with a made-up patient: a saved record with 13 times “Yes” was opened and answered with 13 times “No”. We read the stored rows: `score1` is 13 in OSCAR 19 and 0 in original CARLOS (1f6b9fb1c55), where the old ticks are shown and have to be taken away.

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
* On a database that refuses wrong values, the old programs cannot save such a record: the save is refused as soon as one of these boxes is empty, at the latest at the second save of the record. Read, not run. The new form stores an empty time as no answer, so this does not concern it. The original page of CARLOS stays as it is: this fault is not one of the twelve that this pull request corrects there too.

### COR-125 · Ticks that could not be taken away

* A browser sends nothing for a box that is not ticked. The save action takes the last saved row, removes the answers of the page from it and writes in what the page has sent: OSCAR 19 `FrmAction.java` 169–204, OSCAR Pro 189 ff., original CARLOS `FrmController.java` 268–297. It knows the answers of a page only by the beginning of their names, `pg1_` for page 1. A name that begins with the text of the hidden box `commonField`, here `ar2_`, is removed only when the page has sent it. So an old tick with such a name stays, and it is written into the new row (OSCAR 19 `FrmRecordHelp.java` 155–164).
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
* Original page of CARLOS: corrected in this pull request with commits 023bf24be95, fce9ba1c924 and 937b093426b. A tick can be taken away on every page of the eight forms (the five of this row, both birth summaries and the position hazard form); before, up to 108 ticks of a page could not. The browser sends the list of the tick boxes that the page has shown, and a box on the list without a tick is emptied. Ticks of other pages stay. A record with “Yes” and “No” keeps both until somebody takes one away. Radio buttons are not on the list. A page that sends no list is saved as before. By its author's report the test with a real save (`OriginalBcFormSaveIntegrationTest`) passed 33 of 33 on H2 and on MariaDB, with an empty and with a strict `sql_mode`; that was on the branch of the author, before it was merged. With the program before, 28 of 33 fail on H2, and 27 and 28 on MariaDB. In the state of the pull request it ran on H2 only. 38 of 38 tests of the scripts passed. The paper follows the same list, so a tick that was taken away is not printed.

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

* New form: a second reviewer ran the package. It gave nothing for the first, second, third and fourth row, with a message that begins with “No complete date and time”. We read this message in both packages (`behaviour.json`). Corrected with package commit 1b73d62: “1st stage: this time does not exist on that day (clock change). Nothing was calculated.” The test of both editions passed when we ran it in Node: 01:41 to 01:54 on 2 November 2025 gives 0 hours and 13 minutes.

### COR-87 · Medication history (`bpmh`): family physician

* `setFormBeanFamilyDoctor`: only type 3 has a branch of its own; every other type goes to `getProContactDao().find(…)`. OSCAR 19 `BpmhFormHandler.java` 396–409 (method from 352), OSCAR Pro 342–352, original CARLOS `BpmhForm2Handler.java` 448–463. `DemographicContact` 47–53: 0 provider, 1 patient, 2 contact, 3 specialist.
* The report named the outside specialists as the wrong list. It is the list of professional contacts; the specialists have the branch of their own.
* No result gives an error: the name is read from the result without a check, and the calling page of OSCAR 19 (`BpmhFormRetrieve.java`) catches nothing.
* Source: The same software: for a member of type 0 the care team page asks the provider table (original CARLOS `ContactController.java` 216 and `DemographicContactCreator.java` 128–131). The page that adds a member calls this type “Internal” (OSCAR 19 `procontact.jsp` 70).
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

### COR-194 · An earlier reading in pounds or inches

* `demographicMeasurementModal.jsp`: the list shows value, unit and day, and a click puts the value into the window (OSCAR 19 113 and 146–152, OSCAR Pro 88 and 121–127, original CARLOS 240–252). The unit then stands beside the value there, but only the number is written into the form (OSCAR 19 140, OSCAR Pro 115, original CARLOS 289–294). OSCAR 19 has no Rourke 2020.
* The boxes of the antenatal record say “(cm)” and “(kg)”, `formBCAR2020pg1.jsp` original CARLOS 2379 and 2389.
* Source: The page itself. The reading names pounds, and the box names kg.
* How it was checked: Lines opened, not run. New form: read in the package (`bc-ar-2020`, `behaviour.json`, command `measurement`). It reads readings of any unit, shows the unit with each, and takes the number of the one that is picked.
* For the reviewer: the value could also be converted, after a question. The new form will not do it, so no number stands in the record that nobody has measured or typed.
* Built with engine commit 87165447ffa and package commit 674a767, both needed. The first is in this pull request now, the second is not published yet. The engine decides whether the unit of a reading is that of the box. A reading that names no unit is taken over as before, and the list shows it as it was filed. A reading that names two units, for example “in kg or lbs”, does not settle the unit, so its number is not taken over either.
* The growth charts of Rourke 2009, 2017 and 2020 use the same rule. Readings in grams or metres now count as another unit there too.
* Tests of the engine, by its author's report (state b1908445080), all passed: which words name a unit (41), the operations on readings (114, the whole class), opening and saving with a reading in another unit (6) and the rules for packages (320, the whole class). In a browser, 2 of 2: the list shows the reading, the message comes, and the box keeps its value; a reading in the unit of the box is taken over. The check of all 61 packages with this engine (state 3b0849114cc) accepted 60, by its author's report. It refused `bc-ar-2020`, one of the forms of this entry, for another reason: a rule of the check that was too strict. With the later engine state 007c94b4aba all 61 packages (package commit ef754f3) were accepted, by the report of their author. Forms that were changed after that have to go through the check again; we have no result for them yet.

### COR-199 · A result that the laboratory took back

* The mark is the status of the result in the message of the laboratory (HL7, field OBX-11). It is stored beside the measurement under the name `olis_status`: OSCAR 19 `Hl7textResultsData.java` 125 and 233–238, OSCAR Pro 150 and 283–287, original CARLOS 383 and 458–459. When a report is filed, only the word “DNS” keeps a result out: OSCAR 19 116, OSCAR Pro 139, original CARLOS 366.
* We searched the three programs for `olis_status`. Only the export and import of a chart read it, no form and no list of measurements.
* The Rh form takes the last reading of the types BLDT and RHT without looking at the status: `FrmRhImmuneGlobulinRecord.java` OSCAR 19 and OSCAR Pro 79 and 86, original CARLOS 83 and 90 (`getLast`). The vascular tracker takes the first reading of the list in the same way: `FrmSetupFormAction.java` OSCAR 19 and OSCAR Pro 390–395, original CARLOS `FrmSetupFormController.java` 401–406.
* The program knows the rule already, for one laboratory: `MDSHandler.java` turns the marks D, X and W into “DNS”, with the comment “do not show” at X (OSCAR 19 280, 290 and 293, OSCAR Pro 304, 334 and 343, original CARLOS 401, 431 and 440). Results of this laboratory are therefore not filed when they have such a mark. For the others the letter is stored as it came.
* Source: HL7, table 0085, observation result status. D: “Deletes the OBX record”. W: “Post original as wrong, e.g., transmitted for wrong patient”. X: “Results cannot be obtained for this observation”. https://hl7.org/fhir/R4/v2/0085/index.html
* The report of the laboratory shows the status beside each result (`labDisplay.jsp`, OSCAR 19 2127, original CARLOS 2661).
* When a laboratory sends a newer version of a report, the program takes the values of the version before out of the measurements (OSCAR 19 `Hl7textResultsData.java` 91–107). This works only when it finds that the two reports belong together.
* How it was checked: Lines opened in all three programs, not run.
* No corrections, but additions of the new forms: a preliminary result is filled in as before, with a sentence beside it, and an unknown status is only shown.
* Unit: the program stores the unit of the laboratory beside the measurement (`unit`: OSCAR 19 `Hl7textResultsData.java` 244, OSCAR Pro 294, original CARLOS 462). The instruction that it writes there is the one of the clinic for this type, whatever the unit is. The vascular tracker looks for type and instruction only (`findByIdTypeAndInstruction`, the lines above).
* No readable time: the program files the moment of arrival as the time of the test, OSCAR 19 `Hl7textResultsData.java` 168–178, OSCAR Pro 219–227, original CARLOS 431–437. Nothing beside the measurement says so in words; the text of the report that is stored with it is empty or cannot be read as a time.
* INR record (`bc-inr`): it does not use the measurements. It goes through the reports of the laboratory one after the other and takes every INR with the status “F” from each. It never asks whether a later report is about the same result: `FrmBCINRRecord.java`, OSCAR 19 104–138, OSCAR Pro 103–137, original CARLOS 217–250. So a result that was final once is still offered after a later report has corrected it or taken it back. Lines opened, not run. See also COR-161 and Q-11.
* New behaviour: engine commits c9544ded8cb (measurements), d524fc936be (INR record) and, with new rules, 42276097a58 (merged as bb3e31e85d7), all in this pull request now. We read the rules in the description of the operations (`docs/native-forms/spec/operations.md`, `measurement.latest@1`) and in the program (`ResultVersions.java`, `ReadingDetails.java`). Results of one test and one time are compared, with their units, as soon as one of them is corrected (C), taken back (D, W, X) or not finished. The order is the date and time in the messages of the laboratory, never the order in which the reports came in.
  * The program decides report by report. The last report that says something new counts, with all its results. Another number replaces an earlier one only when it is marked as corrected, or when the earlier one was taken back before.
  * Final 4.1, then “wrong”: the final one is not offered. “This result is not offered, because the laboratory later marked it as "wrong".” Taking a result back counts each time it is said.
  * Final 4.1, then corrected 3.1: only the corrected one is offered, with “This is a corrected result.” The final one is named: “This result is not offered, because the laboratory has corrected it to "3.1".” A late copy of the final one does not take its place.
  * Final 4.1, then “wrong”, then final 2.9: 2.9 is offered.
  * Not clear, so nothing is offered and both are named: corrected 3.1, then final 2.9; corrected 3.1, corrected 2.9, corrected 3.1 again (a late copy or the next correction); no time in a message, or two messages with the same time. For example: “This result is not offered, because a report has "3.1" for the same time, marked as "corrected", and it is not clear which one counts.”
  * A preliminary result gives way to the final or corrected one of the same time, whichever arrived first.
  * A report that calls one result “not obtainable” and has another one for the same test takes nothing back: the other one counts. Within one report a corrected result counts instead of a final one.
  * Different numbers of one type at one time, without a mark of correction: two tests of the laboratory under one type (such as a fasting and a random glucose), two units, or two reports. A form that suggests one value offers neither and names both. A list shows both.
  * Another unit: “This result is not offered, because the laboratory gave it in mg/dL and this form takes it in mmol/L.” When CARLOS does not know the unit, the value is given with a sentence: “The laboratory gave this result in "mmol". CARLOS cannot compare that with the unit of this form.”
  * No readable time of the test: the result gets no value and no date. “This result is not offered, because the report that arrived on 2026-02-03 has no readable time for it.”
  * The newest result is taken back and an older one is valid: the older one is offered with its own day, and the others are named: “Not offered: 4.1 of 2026-02-03 (the laboratory later marked it as "wrong").” The number of the result that itself has the mark is not repeated, because it can belong to another patient.
* What a form cannot know: CARLOS files no measurement for a result without a value, so a “wrong” that comes without one never reaches the chart, and the earlier value is still offered (not in the INR record, which reads the reports themselves). For the laboratories of question Q-82 the filing itself loses the mark or the time. A “wrong” with another time of the test is not taken for the same result: the earlier one stays offered, and the other one is named beside it with its day. A reading that the clinic typed in itself is never held back.
* The packages use this since package commit f9fbef9, not published yet. We ran its tests in Node, with made-up answers of the engine as the earlier rules gave them: `bc-inr.test.js` (27 tests), the test with “(COR-199)” of `bc-ar-2020.test.js` and the one with “(RCOR-39, COR-199)” for the growth charts of Rourke 2009, 2017 and 2020. All passed. The sheet with the growth chart then says “Heights and weights that the laboratory corrected or took back: 1. They are not drawn.”
* The rules as described above were not compiled or tested yet when we read them. Commit a1b5c1e03fb corrects them once more; it is in this pull request too. Their tests are in the same commit (`ResultVersionsTest`, `LaboratoryAnswersTest`, `MeasurementOperationsTest`, `LabResultsOperationTest`). The state 62b9c3c8db2 has this commit, and by the coordinator's report none of its 3,476 tests of the engine failed.
* Tests of the **earlier rules** (c9544ded8cb and d524fc936be), run by their author, not by us. Unit tests and tests with a database in memory: 724 run, 1 failed. That was a stand-in with an old list; it was corrected, and its class then passed (135 of 135). On MariaDB with the tables of Ontario and of BC: readings in the chart 6 of 6 in each; the tests that load from the chart 7 run and 2 skipped in Ontario, 8 run and 1 skipped in BC, none failed (the skipped ones need tables of the other province). With the program before the change, 46 of 203 of these tests fail. Not run: tests in a browser, and the whole engine suite.
* Corrected with commit 6b635dda311, which this pull request has now. In the state 62b9c3c8db2: preliminary 4.1 in a first report, final 4.1 in a second, and a third that marks the final one as “wrong” and repeats the preliminary 4.1. The program looks for the words of a withdrawal that it does not have here, and stops (`ResultVersions.java`, `objection`, 242). Then `measurement.latest` and `measurement.history` give no answer at all. An independent reader found it, a second one confirmed it; we read the lines. Without the first report the same results are read as they should be. Since the correction all three results count here, because a report that also has a result takes nothing back. We read the change and its tests; they were not run by us.
* **Known and not corrected in the state 829f56b8360.** A later independent review found four orders of reports, and a second reader confirmed them. He followed the program line by line and with a small model; nobody ran the program itself. We read the lines (`ResultVersions.java`):
  * Final 2.4; then a report with “deleted 2.4” (or “wrong”) and final 3.1. The new report also has a result, so it takes nothing back (`isTakenBack`, 261), and nothing is compared (`needComparison`, 163). 2.4 and 3.1 both count. The rule was meant for “not obtainable”; here the laboratory has named the number that it deletes. `measurement.latest` offers neither, because there are two numbers; lists, charts and the INR record take both.
  * Final 4.1, “wrong”, preliminary 2.5, final 4.1 again: the last one is taken for a late copy, although it was sent after the mark. Only the preliminary 2.5 is offered.
  * Final 4.1; then a report with “not obtainable” and preliminary 2.5: the final one is called not clear.
  * Final 2.4 and 2.6 in one report; then corrected 3.1 and final 2.6: both numbers of the first report are called corrected to 3.1, also the 2.6 that was sent again.

### COR-22 · Lab requisition 2010: sex on a new order

* `else { props.setProperty("male", "on") }`: OSCAR 19 `FrmLabReq10Record.java` 93–98, original CARLOS 92–96. OSCAR Pro 93–97 is right.
* Source: OSCAR Pro already asks for M before it ticks male.
* How it was checked: Lines opened in all three.

### COR-23 · BC antenatal record 2020, page 1: biological father or donor

* OSCAR 19 `js/formBCAR2020Record.js` 202–205 (copy at 220–233), OSCAR Pro 200–203, original CARLOS 226–229.
* Source: The paper form has an empty box: “Biological father / donor: Surname, given name(s) OR ☐ Same as partner”.
* How it was checked: Lines opened in all three; text of the paper read.
* In the published package the father kept the old name when the partner's name was changed after the tick (run by a second reviewer). The original copies each change while the box is ticked (original CARLOS 253–255). Corrected with package commit 00c3a95: test “lets the name of the father follow the partner while "same as partner" is ticked, and locks it (COR-23)”, passed when we ran it. Opening a record changes nothing.

### COR-24 · BC antenatal record 2003, 2007 and 2012, BC newborn record 2008: answers that CARLOS did not save

* Original CARLOS writes them in other letter case, and `FrmRecordHelp` matches names exactly: `formbcarpg1.jsp` 2024 `pg1_disVbac`; `formbcar2007pg2.jsp` 2970, `pg3` 2829, `formbcar2012pg2.jsp` 3132, `pg3` 2910 `ar2_topVbac`; `formbcar2007pg2.jsp` 1986 and following `pg2_fm1…`; `formBCNewBorn2008pg1.jsp` 1504 and 1509 `Section8Date`, `Section8Signature`.
* OSCAR 19: `formbcarpg1.jsp` 1927, `formbcar2007pg2.jsp` 2301, `pg3` 2169, `formbcar2012pg2.jsp` 2455, `pg3` 2203, `formBCNewBorn2008pg1.jsp` 1050 and 1052. Columns: `V1.0.1__bc_schema.sql` 327, 1191, 1209, 2037; `V1.0.6__restore_live_legacy_bc_tables…sql` 1456, 1458.
* Source: The database columns, the print maps and the OSCAR 19 pages use the same names.
* How it was checked: Names compared by a search in all pages named here and in the migrations; not run.
* Read again by the author of the corrections in the original pages, 22 December 2026, with the same result: “VBAC” on page 1 of 2003 and on pages 2 and 3 of 2007 and 2012, and the 16 boxes for fetal movement of 2007 (`pg2_fm1` to `pg2_fm16`) differ from their columns only in capital letters. The date and signature of section 8 of the newborn record 2008 (`Section8DATE`, `Section8SIGNATURE`) are corrected on the original page with commit 61344921d80 of this pull request.
* The 21 boxes on the original pages: commit f515fe425a4 gives each box the exact name of its column, `pg1_disVBAC`, `ar2_topVBAC` and `pg2_FM1` to `pg2_FM16`, on five pages (`formbcarpg1.jsp`, `formbcar2007pg2.jsp` and `pg3`, `formbcar2012pg2.jsp` and `pg3`). We read the lines. Such a tick was missing on the paper too, because the print list has the name of the column. The owner's answer for these boxes is at the top of the review list.
* Tests, by the report of the author, on H2 only: 72 passed with the corrected pages; with the pages from before, 12 of the same 72 fail, 5 at the save and 7 when the record is opened. One of them ticks every box of all 15 pages of the antenatal and newborn records, saves, and expects every tick in the record. Since 9666248e2bc it also fails when a box has no column.
* Independent review of this commit, by the report of the second reader: all 21 boxes are saved, shown and printed, and a tick can be taken away again. They use 19 columns, because 2007 and 2012 have “VBAC” on two pages each. An empty value from before becomes 0 at the first save, like every other tick on these pages; nothing else that is stored changes. A tick from an OSCAR 19 database, which the page did not show before, is shown now. Not tried: MariaDB and a running CARLOS.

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

* OSCAR 19 and OSCAR Pro `FrmFormAction.java` 162–164: `valid = validate(…)` in the loop, then `valid = ectValidation.isDate(…)`. Original CARLOS `FrmFormController.java` 252–260.
* Source: The form's own range checks and messages.
* How it was checked: Lines opened in all three; not run.

### COR-131 · Vascular tracker: numbers and dates that are none

* The checks use two functions of the Java language that accept more than they should. `isInRange` uses `Double.parseDouble`, which reads “5d” as 5 and “1e2” as 100: OSCAR 19 `EctValidation.java` 105, OSCAR Pro 106, original CARLOS 110. `isDate` uses `SimpleDateFormat.parse`, which stops at the first letter after the day and takes “26” as the year 26: OSCAR 19 163, OSCAR Pro 168, original CARLOS 167. It refuses only years above 9999.
* The reading is filed with the number as typed, and with the date that the same function reads: OSCAR 19 `FrmFormAction.java` 388–405, OSCAR Pro 388–405, original CARLOS `FrmFormController.java` 597–614.
* Source: The form's own messages, “is not in the range” and “is invalid”. A reading of a living patient cannot be from the year 26 or 1026.
* In OSCAR 19 and OSCAR Pro these checks had no effect at all for a reading, because of COR-26. There only the date of the visit could stop the saving.
* How it was checked: Lines opened in all three. The builder ran the two functions of OSCAR 19 as they stand with texts of this kind. What the database does with the year 26 was not tried. The new form was tried with Node, not in a browser: 5d, 1e2, 0x1p3, 2.5f and “0,08” are refused; .08, 2. and +0.08 are accepted, as before. For the date of the visit, 26-1-6, 1026-01-15, 1899-12-31 and 2026-01-15abc are refused when typed; a saved 26-1-5 that nobody changed is kept.

### COR-193 · Day of a reading that goes into the chart

* The check of the day asks only whether the text is a date and whether the year has at most four digits (`isDate`): OSCAR 19 `EctValidation.java` 156–173, OSCAR Pro 157–178, original CARLOS 160–177. The tracker files the reading with this day: OSCAR 19 and OSCAR Pro `FrmFormAction.java` 363 and 388–405, original CARLOS `FrmFormController.java` 563 and 597–614.
* BC antenatal record 2020 and Rourke 2017 and 2020: the window for measurements has a date box without a limit, `demographicMeasurementModal.jsp` OSCAR 19 73, OSCAR Pro 48, original CARLOS 187–190. Its save takes the day as it comes: `MeasurementDataAction.java` 220–236 in OSCAR 19 and OSCAR Pro, `MeasurementDataController.java` 344–356 in original CARLOS. OSCAR 19 has no Rourke 2020.
* The chart sorts the readings by this day, the latest first (`MeasurementDao.java` OSCAR 19 634).
* Source: A reading was measured. Nobody can have been measured tomorrow, or before the birth.
* How it was checked: Lines opened, not run. New form: engine commit 9b74cf5fc41 (`MeasurementAppendOperation.java`, `checkDay`), in this pull request now. Before it no form checked this; in the published packages the window of the antenatal and Rourke records takes the day of today and does not ask for another one. A test covers tomorrow, the day before the birth, today and the day of the birth; we read it, but did not run it. “Today” is the day of the clinic, also just before and after midnight. By the reports of their authors all tests passed (state b1908445080): 10 about the day of a request, with cases for the time zones of Vancouver and Auckland, and 114 that open and save forms on MariaDB, with the tables for Ontario and for BC.

### COR-27 · Health passport (`health-passport`): influenza, hepatitis A and hepatitis B on a new passport

* OSCAR 19 `formbchppg1.jsp` 108, 117, 120 ask for Flu, HepA and HepB; its `PreventionItems.xml` 295, 348, 369 and `update-2024-09-14.sql` 6 and 10 use Inf, HA and HB. OSCAR Pro is consistent with itself; original CARLOS translates old names.
* Source: The same OSCAR 19 release renames the types in its own update script.
* How it was checked: Lines opened; not run.

### COR-86 · Vascular tracker (`vascular-tracker`): flu shot in the list of medicines

* OSCAR 19 `FrmSetupFormAction.java` 263 and 291 with `FrmToXMLUtil.java` 373–383, OSCAR Pro the same lines, original CARLOS `FrmSetupFormController.java` 296 and 335–350. The query is `BillingDao.findBillings` (OSCAR 19 93–122, OSCAR Pro 152–181, original CARLOS `BillingDaoImpl.java` 114–143): entities Billing and BillingDetail only.
* The report said that nothing is ever shown in Ontario. That goes a little too far: the separate page for flu billing (`dbAddFluBilling.jsp`, original CARLOS `FluBillingAddController.java` 192–229) still writes to the old tables, so a shot billed there was shown. That is why both places must be searched.
* In OSCAR 19 and OSCAR Pro the same function also decides whether “flu shot done this season” is sent in the exported data (`FrmToXMLUtil.java` 133–135).
* Source: The same software: the flu report reads Ontario claims from the new tables (`RptFluReportData.java`, OSCAR 19 136, OSCAR Pro 143, original CARLOS 145).
* How it was checked: Lines opened in all three.

### COR-28 · Mental Health Act Forms 1, 14 and 42, chart checklist: impossible dates

* OSCAR 19 `formMentalHealthForm1.jsp` 266–279, `formMentalHealthForm14.jsp` 263–275, `formMentalHealthForm42.jsp` 267 and `formbcclientchartchecklist.jsp` 286–322; OSCAR Pro one or two lines later. A count of the controls shows that none of b_dateSigned, o_specimenCollectionDate, birFHR and birTimeDate1 to 5 exists on these pages; the checklist of OSCAR 19 has only pg1_formDate, so that one date was checked and the others were not.
* Source: The page has a date check whose field names do not exist on the page. The missing field stops the script with an error, and the browser then sends the form.
* How it was checked: Lines opened and field names counted by script in both. A comment in original CARLOS (`formMentalHealthForm14.jsp` 281–282) reports the same: every save threw an error and the form was sent unchecked. Not run.
* Printing after a refused check: engine commit 86b1baad016, in this pull request now. Before it the new form gave no paper as long as such a date stood on the page. The original pages print and save whatever is typed.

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
* How it was checked: Lines opened in all three. A second reviewer ran OSCAR 19 (Ontario): “ON” stands beside the health number on the paper that was printed before the save, and it is missing on the paper of the saved order. We compared the words of both papers.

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
* The program in this pull request now: the rule for one person with several entries and for hidden entries stands in `docs/native-forms/spec/operations.md`, `directory.specialist@1`, and in `SpecialistDirectoryOperation.java`. “The same person” means the same name. When two entries differ only in the zeros of the number, the one that is written as in the chart is used. Read, not run by us. The page has no sentence yet for the case that only a part was filled in.

### COR-37 · BC newborn record 2003, pages 2 and 3: date of the page

* OSCAR 19 `formbcnewbornpg2.jsp` 564–566 and `pg3` 554–556, OSCAR Pro 566–568 and 556–558. Original CARLOS 604–606 and 590–592 are right.
* Source: The page's own column.
* How it was checked: Lines opened in all three. Run in OSCAR 19 on 22 December 2026 (Stable 2026 build 5040, BC, made-up patient): page 2 was saved with 1 November and page 3 with 2 December. The row had both dates. When the pages were opened again, both showed 22 December, the date of page 1. Page 2, printed from there, had this wrong date on paper too. The next save was not tried.

### COR-38 · BC antenatal record 2007, page 1: “US performed”

* The tag before it is not closed, so the browser reads the tick box as a part of the date box: OSCAR 19 `formbcar2007pg1.jsp` 1470–1475, OSCAR Pro 1472–1477, original CARLOS 1624–1630. The checker of an earlier search said that OSCAR Pro and CARLOS have the box; they have the same error.
* Column: OSCAR 19 `oscarinit_bc.sql` 1783. Print: `bcar1PrintCfgPg1_2007.txt` 110.
* Source: The database column and the place on the print exist.
* How it was checked: Lines opened in all three; the piece of page was put through an HTML parser: one text box, no tick box.
* Original page of CARLOS: corrected in this pull request with commit f4aaeb0936b. The tag of the date box is closed now (`formbcar2007pg1.jsp` 1627). The owner answered yes to question Q-80 on 22 December 2026. The column (`pg1_eddByUsPerf`, `V1.0.1__bc_schema.sql` 915) and the place on the paper (`bcar1PrintCfgPg1_2007.txt` 110) were there before. We put the new piece of the page through an HTML parser: a text box and a tick box. A test of this commit asks every corrected page that no box swallows the next one; we ran it, and it passed.
* The original page in a running CARLOS for BC, by the report of a tester, with a made-up patient. Before the correction the page had no box. The date 24/06/2027, 12 weeks and 3 days were saved, the tick stayed 0, and the paper had no mark. After the correction the box can be seen and ticked. The tick is stored, comes back when the record is opened, and is a cross at its place on the paper. A save of page 2 keeps it, and it can be taken away again; the older version keeps its tick. All 12 checks passed. We read the list of results and looked at pictures of the page and of the paper.
* The commit had left a single “/” as text before the box, the end of the broken tag. It is removed now. The trial was begun again without it, and the first ten checks passed, the print among them. Then the browser had stopped, so taking the tick away with a save was tried only before the “/” was removed.

### COR-179 · BC antenatal record 2007, pages 2 and 3: name of the doula

* The tag of the table cell is not closed, `<td<input type="text" name="pg2_doula" …`, so the browser makes one unknown element of it and no box: OSCAR 19 `formbcar2007pg2.jsp` 2410 and `formbcar2007pg3.jsp` 2278, OSCAR Pro 2412 and 2280. Original CARLOS is right (3095 and 2954), and so is the edition 2012 of OSCAR 19 (2650 and 2431).
* Source: The database columns `pg2_doula` and `pg3_doula` (`oscarinit_bc.sql` 2047 and 2049) and the place on the print (`bcar2PrintCfgPg1_2007.txt` and `bcar2PrintCfgPg2_2007.txt` 362) exist.
* How it was checked: Lines opened in all three; the piece of page was put through an HTML parser, which found no box. Not opened in a browser.

### COR-180 · BC antenatal record 2012, page 3: calendar icons

* The icons `ar2_2USoundDate_cal`, `ar2_3USoundDate_cal` and `ar2_4USoundDate_cal` are on the page: OSCAR 19 `formbcar2012pg3.jsp` 2305, 2327 and 2349, OSCAR Pro 2307, 2329 and 2351, original CARLOS 3023, 3046 and 3069. The list at the end of the page that starts the calendars names only the first ultrasound: OSCAR 19 2502–2521, OSCAR Pro 2504–2523, original CARLOS from 3173.
* Source: The icon of the first ultrasound date, right above, opens a calendar.
* How it was checked: Lines opened in all three. Read, not clicked.

### COR-39 · Best possible medication history (`bpmh`): “Prepared by” and “Prepared on”

* OSCAR 19 `BpmhFormHandler.java` 308–345 and `OscarAppointmentDao.java` 77–78 (newest first, only deleted ones left out); OSCAR Pro 278–303. The user cannot change the two texts (OSCAR 19 `formBPMH.jsp` 102–133). Original CARLOS `BpmhFormRetrieveController.java` 288, 525, 535–537.
* Source: The captions “Prepared by” and “Prepared on”; the family doctor has a separate place on the form.
* How it was checked: Lines opened in all three; not run.

### COR-186 · Best possible medication history: “Prepared by” of a saved list

* OSCAR 19 `BpmhFormHandler.java` 274 stores `Integer.parseInt` of the number, 212 looks the clinician up with this whole number; OSCAR Pro 252 and 204. The column is a whole number (`FormBPMH.java` 54–55). When nobody is found, 308–345 takes the patient's own doctor, then the clinician of the latest appointment, and sets the day of the list to the day of that appointment.
* A number with letters could not be saved there at all.
* Original CARLOS keeps the exact number beside the medicines when it has zeros in front, fewer than six digits or letters (`BpmhForm2Handler.java` 238–243 and 348–364), and looks for zeros in front in old lists (289–300).
* Source: The program contradicts itself: the number of the person who saved the list and the number that is looked up are different.
* How it was checked: Lines opened in all three, not run. The published package looks only at the whole number. A second reviewer ran its rules in Node with made-up clinicians: for a list of CARLOS by “DOC1” it named the user of the system, and for “0123” the clinician 123.
* New behaviour: package commits 57bef78 and b737dbf. For a list with the exact number the form looks only for this number. For an old one it tries every number of zeros up to six digits and gives a name only when exactly one clinician has it, as original CARLOS does. When the clinic has 123 and 0123, it says “Unknown (123)”. We ran the tests of this form in Node: 51 of 51 passed. No server, no database. Not in a published form package yet.
* What stays: when 0123 is no longer in the list of clinicians and 123 is, an old list names 123, in original CARLOS too. Nothing in the old list tells the two apart.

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
* The chart gets a result only when it does not have the same one yet, and the comment is a part of this comparison: `FrmFormAction.java` 376–412, the same in OSCAR Pro. A comment that changes with every save makes a new result of it.
* Source: The typed text.
* How it was checked: Lines opened in both. A second reviewer ran OSCAR 19 (BC, 11 visits) with the list of measurement types completed for this run (S06 of the register): a save without a change doubled the apostrophes again. We read his file for one enrolled patient. The first “Save and Exit” filed six results, among them an HbA1c with the comment “patient''s lab”. The second one, without a change, filed the HbA1c again with “patient''''s lab”; the five others were not repeated. By his report original CARLOS filed the same six and added nothing at the second save.

### COR-43 · Most forms: a quotation mark (") in a one-line box

* The page writes the value without protection: `value="<%= props.getProperty("other1Name", "")%>"`, OSCAR 19 `formalpha.jsp` 380; the first quotation mark ends the box. A count of this way of writing: 125 form pages in OSCAR 19 and 144 in OSCAR Pro. Original CARLOS corrected most pages (for example `formalpha.jsp` 330), but not `form2minwalk`, `formadfv2`, `formannualfemale`, `formannualmale` and their V2 pages, `formcaregiver`, `formchf`, `formcostquestionnaire`, `formgripstrength`, `formimmunallergy`, `formintakeinfo`, `formmmse`, `formperimenopausal`, `formPositionHazard`, `formSatisfactionScale`, `formSelfAssessment`, `formselfefficacy` and `formselfmanagement`. (Three boxes of `formbcar2012pg1` stood in this list by mistake: that part of the page is switched off.)
* The comparison run on a running OSCAR 19 build 5040 saw it on ALPHA (four boxes), heart failure (27) and the three lab requisitions (6, 30 and 31). Its result file for ALPHA was read (first save complete, page “0941 É”, second save “0941 É”).
* Source: The stored text itself.
* How it was checked: Lines opened in all three, pages counted by script. The effect was seen by the comparison run on OSCAR 19. In original CARLOS a tester saw it on the page of the position hazard form, see below, and a trial saw it before the correction of COR-205; both by report. For its other pages and for OSCAR Pro it is read, not run. All this was before the correction.
* Seen in a running original CARLOS, by the report of a tester: on the page of the position hazard form (`formPositionHazard.jsp` 185–191) the text F "q" 1 was typed into the boxes “Position” and “Department” and saved. The record had the whole text. When the form was opened again, both boxes showed only “F”. After the second save only “F” was stored. In a second trial for Ontario a report with a quotation mark in its answers was opened and saved without a change: 20 of its 92 answers were cut in the record. We read the lists of results.
* Counted again by script in the state 33ce2cc2505, in the folder of the original forms: 45 files still wrote values without encoding, and 27 of them did so in boxes for text or numbers. Of the pages named above only `form2minwalk` is corrected (S01, S03). The others of the 27 are `formCESD` (one box), `formDischargeSummary`, `formcounsellorassessment`, `formreceptionassessment`, `formlabreqprint`, and guides III and IV of Rourke 2017 and 2020. The other 18 write only names, dates, technical values or the data of a print or a graph. Rourke 2006 and 2009 were corrected before (COR-205).
* **Corrected in the original pages too,** commit 56632c86865, project number 3050. 44 of the 45 files are changed. The last one, the print of the annual exam for women (`formannualfemaleprint.jsp`), writes only a picture of a ticked or an empty box in these places, 64 of them, and needs nothing. Each value is written in the way that fits its place, so quotation marks, “<”, “>” and “&” come back as they were typed. What is stored does not change. Two growth charts, `graphHeadCirc` and `graphLengthWeight`, also write the name and the values as text. We read the change of the growth charts and samples of the other files. A later commit, a67893af1ad, changes only the checks. By the coordinator's report the test of the pages passes, 95 of 95; with the old pages 46 of its tests failed (96 at that time). All changed pages can be compiled. For the trial in a running CARLOS see the next point.
* **The corrected pages in a running CARLOS (state 3540b99ee51), by a second reviewer.** We read the result files: all 61 forms, 55 in BC and 6 in Ontario, two saves each. None failed; 8 of the 122 cases wait for the answer to Q-26. By our count of these files 4,116 texts with a quotation mark, in 50 forms, came back whole. In 44 boxes another text came back, and in none of them was it cut at the quotation mark. In 36 the page took the name, address or number from the chart again (BC antenatal record 2012, counselling note). Two are scores that the page calculates. Three have a blank in the place of a line break (WorkSafeBC, COR-207). One lost its last character, because it was longer than its column (COR-89), and in two the page added a blank or a line break. Among them is the position hazard form, where a tester had seen the fault before. The discharge summary and the counsellor and reception assessments belong to none of the 61 forms, so they were not run.
* For developers: `node scripts/encode-legacy-form-values.js --check <page>` names the places of a page. Before the correction it named these 45 files among all 143 pages of the folder, with 1,497 values. A test now goes through all pages and fails when one of them writes a saved value without encoding (`scripts/legacy-form-value-encoding.test.js`).

### COR-200 · Chart checklist and internet access: an apostrophe in a one-line box

* These pages write the value between single quotation marks, without protection, so the first apostrophe ends the box. Chart checklist: `formbcclientchartchecklist.jsp` OSCAR 19 516–518, 571–572, 621–622, 672–673, 716–717, 853–854, 901–902 and 943–944, OSCAR Pro from 496 in the same way. Original CARLOS protects the text there (527 and following). Internet access: `internetOtherTx`, `timeDaily` and `timeWeekly`, `formInternetAccess.jsp` OSCAR 19 188, 201 and 207, OSCAR Pro 189, 202 and 208; original CARLOS 197, 209 and 217, without protection too.
* We searched the form pages of OSCAR 19 and of original CARLOS for this way of writing. No other box for typed text has it.
* It is not the fault of COR-43. There the text stands between double quotation marks and ends at a double one. An apostrophe is much more common.
* Source: The stored text itself.
* How it was checked: a second reviewer ran the chart checklist in OSCAR 19 (Stable 2026 build 5040, BC) in a browser with a made-up text that has an apostrophe in each box. We read the result file: all 17 texts were stored whole, were cut when the form was opened again, and were cut in the next saved version. In original CARLOS (1f6b9fb1c55) a second reviewer saved and reopened the chart checklist with such a text: it stayed whole.
* Internet access was run in the same way in OSCAR 19 and in original CARLOS (1f6b9fb1c55), both Ontario. We read the stored rows. “FAKE daughter's home” in the box for the place was stored whole at the first save. Opened again, the box showed “FAKE daughter”, and the next save stored only that. The boxes for the hours were not tried with an apostrophe. OSCAR Pro is read, not run.
* New form: the page puts the text into the box as text, not as a part of the page (`controls.js`, read). Not run with such a text in these two forms.

### COR-205 · Rourke 2006 and 2009, original pages: text that comes back cut or changed

* It is the fault of COR-43 on the original pages of two editions. The page writes the stored text into itself without encoding, in one-line boxes and in large boxes. Large boxes do not end at a quotation mark, but the browser reads “&” with certain letters, for example “&para” or “&not”, as another character.
* Original CARLOS, for example the signatures `formrourke2006p1.jsp` 1306–1312, `p3` 1604–1610, `p4` 1823–1829, `formrourke2009p1.jsp` 1693–1699, `p3` 1902–1908, `p4` 2225–2231. OSCAR 19 in the same order: 1380–1386, 1691–1697, 1881–1887, 1735–1741, 1935–1941, 2258–2264. OSCAR Pro: 1382–1388, 1693–1699, 1883–1889, 1736–1742, 1936–1942, 2259–2265.
* Guide II of both editions was right in original CARLOS, for text and for ticks. In OSCAR 19 and OSCAR Pro it has the fault too (`formrourke2006p2.jsp` 1575–1581 and 1577–1583, `formrourke2009p2.jsp` 1785–1791 and 1786–1792).
* What the correction encodes, counted by script in the state before it (dc72693db95):

  | | Large boxes | Signatures | Measurements | Other short box | Name and birth date of the child | Technical values |
  | --- | ---: | ---: | ---: | ---: | ---: | ---: |
  | 2006, guide I | 8 | 3 | 13 | 0 | 2 | 4 |
  | 2006, guide III | 11 | 3 | 9 | 0 | 2 | 3 |
  | 2006, guide IV | 7 | 3 | 8 | 0 | 2 | 3 |
  | 2009, guide I | 21 | 3 | 13 | 1 | 2 | 3 |
  | 2009, guide III | 16 | 3 | 9 | 0 | 2 | 0 |
  | 2009, guide IV | 20 | 3 | 8 | 0 | 2 | 0 |
  | 2009, page around the guides | 0 | 0 | 0 | 0 | 1 | 1 |

  These are 162 boxes for typed answers and 27 other values, 189 together. The five large boxes of 2006 that were corrected before (RCOR-38) are not among them.
* Commit f4aaeb0936b names 552 values. The other 363 are the ticks of guide II, 118 in 2006 and 245 in 2009. They were encoded already, and the commit encoded them a second time, because the script that counts did not see this at a tick. Nobody could see a difference: we put such a tick through an HTML parser, and the box was ticked as before. Commit 33ce2cc2505 took this back. Guide II of both editions is again as it was before (compared with dc72693db95), and the script knows such a tick now.
* 18 date boxes of these guides were encoded in another way (`UtilMisc.htmlEscape`). They were right and stay as they are.
* The measurements of the visits take only numbers when the page saves (`checkMeasures` in `formrourke2006p1.jsp` 220 and in `formrourke2009complete.jsp` 272), so there it can concern only a record that came in another way. The four measurements at birth on guide I have no such check: a length such as 1'8" became 1'8.
* The next save: Rourke 2006 saves one guide, `formrourke2009complete.jsp` 719–728 holds all four guides and saves them together. Each save adds a version (`FrmRourke2006Record.java` and `FrmRourke2009Record.java`, `saveFormRecord`), so the version before still has the whole text.
* Question Q-79 named only the 65 boxes of Rourke 2006. The edition 2009 has 97 more.
* Source: The stored text itself.
* How it was checked: Lines opened in all three programs, places counted by script. The changed characters were tried with an HTML parser. By the coordinator's report a trial in a running CARLOS (BC) saw the fault before the correction. The test of the pages (`scripts/legacy-form-value-encoding.test.js`, state 33ce2cc2505) was run by us: 45 passed.
* New forms: that of 2006 was opened in Node with such texts in all 65 boxes, and each text was kept letter by letter. That of 2009 uses the same program for its boxes (`controls.js`, read); it was not tried with such texts.
* Other original pages had the same fault. They are corrected too, see COR-43.
* **The corrected pages in a running CARLOS,** by the report of a tester, with a made-up child: for BC and for Ontario, both with commit 33ce2cc2505. The boxes for free text got quotation marks, apostrophes, the signs “<”, “>” and “&”, “&amp;”, an accented letter and, in large boxes, a line break. The other boxes got numbers and dates, and a third of the ticks was set. Then the visit was saved, opened, saved again without a change and opened again.
  * Rourke 2006: 102 texts and 514 ticks on the four guides, 118 of the ticks on guide II. All are in the record and on the screen as they were typed, also after the second save.
  * Rourke 2009: 137 texts and 1,075 ticks, with the same result. Two things are as before the correction and no fault of it: in two large boxes the browser adds line breaks (D47), and the box for the postal code always takes that of the chart.
  * Paper: every large text that has a place in the print list is whole. In 2009 these are 39 of 74. The other 35 large boxes have no place in the print list of any of the three programs (counted by script), so their texts are not on the original paper; see RCOR-40 and D03.
  * The first two growth charts of each edition open.
  * We read the list of results.

### COR-44 · BC antenatal record 2020: a page with many answers

* OSCAR 19 `oscarinit_bc.sql` 2521–2540 and lines 1517 and 1527 of `patch.sql` in package 5040: ``UNIQUE KEY `form_data` (`form_id`,`page_no`,`field`(20))``. Full key: OSCAR 19 `update-2021-10-20.sql`, OSCAR Pro `oscarinit_bc.sql` 5313–5331, original CARLOS `V1.0.6…sql` 138–158.
* `FrmBCAR2020Action.java` 187 and 193 store the answers in groups of 50, and each group is final on its own (`AbstractDao.java` 73–96). A search of the pages finds 30 groups of names with the same first 20 characters on page 1 (115 names), 17 on page 2 and one each on pages 3 to 5.
* The comparison run on build 5040 got the error 500 with “Duplicate entry '25-1-t_obHistoryLabourDur' for key 'form_data'” and found 51 of 155 answers stored on page 1; pages 2, 3 and 4 failed in the same way.
* Source: OSCAR Pro, original CARLOS and the OSCAR 19 update script of 2021-10-20 use the full name.
* How it was checked: Lines opened in all three, names counted by script. The effect was seen by the comparison run only.

### COR-190 · BC antenatal record 2020: sign-offs on pages 2 and 3

* `t_signOffsName1` to `3` and `t_signOffsSignature1` to `3` stand on both pages: OSCAR 19 `formBCAR2020pg2.jsp` 1105 and 1111, `formBCAR2020pg3.jsp` 477 and 483. The save looks up the old answer by the name of the box and does not look at the page: OSCAR 19 `FrmBCAR2020Action.java` 164 and 278–288, OSCAR Pro 142 and 256. When both pages have the answer, it gets the one of the other page or the later one. Original CARLOS looks up name and page (`BCAR2020FormSaveService.java` 133 and 157–160).
* The confirmed due date and the details of the patient stand on several pages, too. The program knows them as shared answers (`FrmBCAR2020Record.java` 58–59), so they are right.
* Source: The two pages are signed separately, and the program contradicts itself: it stores the page with each answer.
* How it was checked: Run in OSCAR 19 (Stable 2026 build 5040) by a second reviewer, twice. The key of the table was changed for this run, see COR-44; this fault does not depend on it. We read the stored rows. Before: page 2 “FAKE MIDWIFE A” and “FAKE SIGN A”, page 3 “FAKE DOCTOR B” and “FAKE SIGN B”. The name on page 2 was changed to “FAKE MIDWIFE C”. After: page 2 “FAKE MIDWIFE A”, page 3 “FAKE MIDWIFE C” and “FAKE SIGN B”. The removal of a name was run in both directions, and we read the stored rows. The name on page 3 was emptied: afterwards the name on page 2 was empty, too, beside “FAKE SIGN A”. Two names and a signature on page 2 were emptied: the same three boxes of page 3 were empty after this save. OSCAR Pro was only read.
* New form: the two pages have separate answers (`storage.json`, keys `[2, …]` and `[3, …]`). We ran the rules of the package in Node, without a browser and a database: after a change and after the removal of the name on page 2 the answers of page 3 were the same as before.

### COR-191 · BC antenatal record 2020, page 1: seven ticks

* The page switches a box off as long as the question above it is not ticked, and then empties the value that the browser would send: `formBCAR2020Record.js`, function `disableField`, OSCAR 19 398–409, OSCAR Pro 395–406. After the box is switched on again, a tick is sent as an empty text, and the save leaves it out. Which boxes: OSCAR 19 136 and 191. Original CARLOS corrected the function (423–441).
* Source: The page shows the tick, and the record does not have it.
* How it was checked: Run in OSCAR 19 (Stable 2026 build 5040) by a second reviewer, with the key of the table changed as in COR-190. We read the record of the run. First Nations, Status, Live on reserve, Substance use and Methadone were ticked and saved. Opened again, only First Nations and Substance use were ticked. Hypertension and type 1 diabetes, ticked in the same visit under their “Yes”, were there. The reviewer went through all 185 boxes of page 1 by script: these seven are emptied, and none on pages 2 and 3. When the record is opened with the question above already ticked, the seven can be stored; this was read, not run.
* New form: we ran the rules of the package in Node, without a browser and a database. The two questions and four of the seven ticks below them (Status, Live on reserve, Methadone, Suboxone) were set in one new visit, and all stayed set.

### COR-171 · Large boxes with several lines, on paper

* CARLOS draws the answer of such a box with `PdfFonts.showTextAligned`: original CARLOS `FrmPDFServlet.java` 739 and `PdfFonts.java` 207–213. This calls a function of the PDF library that draws one line at one point, and what follows the first line break is dropped. OSCAR 19 (604) and OSCAR Pro (634) use `cb.showTextAligned`, which knows no line break and draws everything in one line.
* Since when: commit 7b43f223b3 of 24 October 2026 (#5175) replaced the call, to print characters that the standard typefaces do not have. We read the file on GitHub in 2026.08.0-alpha1, 10, 19 and 20 (old call), in beta2, 3, 5, 6, 7, 8 and 10 and on 22 December 2026 in `release/2026.08` (b6c38a0af1c, 707, 730 and 739) and in beta11 (the same file as in d09ece3da), new call. By the source, paper from the alphas looks like that of OSCAR 19; not run.
* Which boxes: we compared the print lists of the forms with the large boxes of their pages, in OSCAR 19 and in original CARLOS. A box is concerned when its line in the list names no width and height. In the forms of this page these are `bcar1PrintCfgPg1.txt` (`pg1_curMedic`, `pg1_operationSpec`, `pg1_cvOrRespSpec`, `pg1_disOtherSpec`), `bcar2PrintCfgPg1.txt` and `Pg2` (`ar2_probComment`), `bclb2008PrintCfgPg1.txt` 247 and 249, `bcNB2008PrintCfgPg2.txt` and `Pg3` (`Section16Text`, `ProblemsrequiringFollowup`) and `PositionHazardPrint_pg2.txt` (`Nanotechnology`, `AdditionalNotes`).
* Source: The program contradicts itself: the record and the screen have all lines.
* How it was checked: a second reviewer ran original CARLOS (d09ece3da) with made-up patients: each box was filled with two or three lines, saved, opened again and printed. We read the stored rows and the text of the PDF files. All lines were stored and shown, and only the first one was on the paper, in all boxes except the two of the hazard form, which were only read. OSCAR 19 (Stable 2026 build 5040) was run for current medications, operations, the two boxes of the birth summary and page 2 of the newborn record: “FAKE-methyldopa 250 mg bidFAKE-insulin NPH 10 units hsFAKE-labetalol 100 mg bid”. The two calls were also tried alone with the PDF library of CARLOS, with the same result.
* Written in one line with commas, in “Current medications” of the antenatal record (original CARLOS, run by the second reviewer; we read the rows and the PDF files): 52 characters were all on the paper, the last ones in the next box; 83 characters too, from the middle of the second medicine on in the next box, and hard to read when that box has a text of its own; of 116 characters the last 19 were missing at the edge of the paper. The box is about 190 points wide. The other boxes were not measured.
* New behaviour: the packages of the birth summary, the newborn record and the hazard form give these boxes a height and wrap the lines. The five boxes of the BC antenatal record 2003 have none, and there the engine puts one blank in place of a line break (`MarkSheet.java`). Decided on 22 December 2026: these five get their own lines too, over the whole height of the box, and “; ” only where one line has room. Built in package commit 8555015, not published yet. The package test `several-lines.test.js` (commit 865ec73) asks for each of these boxes that the paper gets the whole answer, with room for its lines. We ran it, and it passed. No paper was looked at yet.
* Forms that a clinic has made itself (eForms) with a print list of their own use the same call (`EFormPDFServlet.java`), so they may lose lines too. They are not part of this work, and this was not run.
* New forms, a box with room for one line only: the engine puts “; ” between the lines, and the paper says so. Built with engine commit 870fde2395f, in this pull request now. The tests of the engine passed (state 03745282a15, the run named under COR-94), and the program before this change (322fd6a970a) fails the four tests for it. Not looked at on paper.
* The new print on paper: we looked at two papers of page 1 of the BC antenatal record 2012 with made-up allergies in lines of their own (engine state fe4b6d3a1e5). Two allergies stand in the box as “FAKE latex: hives; FAKE iron: rash”. Four do not fit: the box says “See (a) on the added page”, and page 2 has all four, each on its own line.
* Original page of CARLOS: corrected in this pull request with commit 968f858f8ee. The large boxes have their size in the print list now, and every line of the answer is printed. An answer that does not fit into its box is set in smaller letters, down to 6 points. If that is not enough, its place shows the beginning and “See (a)”, and the whole answer stands on a page “Continued answers” behind the form. What fitted before looks as before, except the type of birth of the BC antenatal record 2003: it now ends at its column. The author's tests are read by us, not run.
* Commit 105320f7a1e, after a trial in a running CARLOS: on the BC antenatal record 2003 the last line of a long summary ran through the word “SIGNATURE:”. Its box ends above that word now. In every form an answer in smaller letters that filled its place exactly could be cut there, because the width of each letter is rounded; the whole answer then stood on the added page. Now the letters get a little smaller until the answer fits. By its author's report 85 tests passed, and 15 of them fail with the program before. The coordinator looked at the pictures of the three antenatal sheets (2003, 2007 and 2012). We read the commit.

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
| the same, six times for the drug levels | 78–83: 20 points, one line | 14:35, 16:45, 08:15, 20:25, 10:55, 22:05 | 14:3, 16:4, 08:1, 20:2, 10:5, 22:0 | 14:3, 16:4, 08:1, 20:2, 10:5, 22:0 |
| the same | the same | 1435, 2:35pm, 0815, 8:15am, 2200, 10 PM | 1435, 2:35, 0815, 8:15, 2200, 10 | 143, 2:35, 081, 8:15, 220, 10 |
| the same, age of a child in days and hours | 70 and 71: 20 points | “12 m”, 1435 (12 and 36 were whole) | whole | 12, 143 |
| the same, source of a swab | 99: 66 points | “endocervical swab” (“cervix” was whole) | whole | “endocervical” |

* How it was checked: a second reviewer ran all texts of the table except the operations with made-up patients in OSCAR 19 (Stable 2026 build 5040) and in original CARLOS (d09ece3da). We read the saved records, which had the whole text each time, and the PDF files. The operations were calculated only, with the call of the print program, the numbers of the print list and the PDF library of each program (OpenPDF 1.3.30 with Helvetica, 3.0.5 with DejaVu Sans). OSCAR Pro was read, not run. In the BC antenatal record 2007 the box for the type of delivery is 56 points wide, and every choice was complete.
* Run by a second reviewer with made-up patients, and read by us in the PDF files: OSCAR 19 (Stable 2026 build 5040) printed the sources of three swabs on the laboratory requisition 2010 without their last word, `m_otherSwabsSource`, `m_chlamydiaSource` and `m_woundSource`, and two telephone numbers without their end.
* The edge of the paper, run in OSCAR 19 and in original CARLOS (d09ece3da), read by us in the PDF files: BC labour and birth summary 2008 and the older edition, initials for the sponge and needle count and two answers about oxytocin (`bclb2008PrintCfgPg1.txt` 188, 226 and 228); BC newborn record, edition before 2008, pages 2 and 3, the six dates of the referrals (`bcnb2PrintCfgPg1.txt` 116–126); BC newborn record 2008, among others `Section17OtherHospitalSpecifyPg3` (`bcNB2008PrintCfgPg3.txt` 133), which has room for about 19 letters in OSCAR 19 and 18 in CARLOS. “Victoria General Hospital” does not fit; this is calculated from the widths of the letters.
* CARLOS has the typeface DejaVu Sans in the paper, OSCAR 19 names Helvetica. DejaVu is wider, so about a tenth less fits into a line. On a computer that shows Helvetica with another typeface this can differ.
* New behaviour: each box of a package has a width and a smallest size of the letters (`reports.json`), and what does not fit goes to an added page. We looked at the paper of the BC labour and birth summary 2008, made by the new print program from the same made-up record: “(g) Sponge Count Correct Initials” and “(h) Needle Count Correct Initials” stand there with their whole text. The boxes for medications and operations of 2012 and four comments of the older newborn record (`pg1_phy4Comm`, `phy8`, `phy10`, `phy11`) had one line only, so a second line was joined with a blank; package commit 8555015 gives them the whole height. The package test `several-lines.test.js` covers these six boxes. We ran it, and it passed. The commit is not published, and no paper of it was looked at.
* COR-149 is the same kind of mistake in another print program, and COR-171 is another cause: there a line break ended the text.
* The date of birth on the laboratory requisition 2010 has the same cause. It has a number of its own, COR-203.
* Rourke 2006, signatures: their boxes have a fixed size too (`rourke2006printCfgPg1.txt` 162–164 and `rourke2006printCfgPg2.txt` 203–205). A second reviewer printed a made-up visit in OSCAR 19 (Stable 2026 build 5040) and in original CARLOS (1f6b9fb1c55), both BC. We compared the twelve stored signatures of 24 or 25 letters with the PDF files and looked at guides I and II. In original CARLOS the signatures at 1 week, at 1 month and at 6 months lost their last word, in OSCAR 19 only the one at 1 week. The others were whole, and so were all twelve of Rourke 2009 in both programs. New form: the boxes have a width and a smallest size of the letters like the others (read); no paper was looked at.
* Original page of CARLOS: corrected in this pull request with commit 968f858f8ee. An answer that does not fit into its box is set in smaller letters, down to 6 points. If that is not enough, its place shows the beginning and “See (a)”, and the whole answer stands on a page “Continued answers” behind the form. What fitted before looks as before, except the type of birth of the BC antenatal record 2003: it now ends at its column. The author's tests are read by us, not run. The review found four places on paper that were still wrong with it; they are listed under “Independent review” in the review list, and a further commit of the same push corrects them.
* The times of the laboratory requisition 2010, by the report of a second reviewer: the same two made-up orders in OSCAR 19 (Stable 2026 build 5040) and in original CARLOS (1f6b9fb1c55), both Ontario. We read the result files of both, with the stored texts, which have every time whole, and the words of the papers, and the two stored rows of CARLOS. The other text boxes had their usual answers whole in both programs, except the date of birth in CARLOS (COR-203). A digit of DejaVu Sans in 8 points is 5.1 points wide, one of Helvetica 4.4. So “14:35” needs 23 points in CARLOS and just over 20 in OSCAR 19 (calculated); the box has 20. The requisition 2007 has no limit at these places (`labReqPrint07.txt`), and both programs print the same times whole there.
* Which versions print the times like this: the print list is the same file in 2026.08.0-alpha1, 18, 19 and 20 and in beta2, 3, 5, 6, 7, 8, 10 and 11 (compared on GitHub). “14:35” has no room with either typeface, so every one of these versions cuts the times with a colon. The times without a colon need the wider typeface, which is there from alpha19 to beta11 (COR-203). Not run.
* The original page of this pull request prints them whole (968f858f8ee). The coordinator printed the same times with the print program of a5fa140af9d and both print lists of the form, without a server. We read the four PDF files and looked at the picture: 14:35, 16:45, 08:15, 20:25, 10:55, 22:05 and “10 PM” stand whole in their boxes in letters of 6.5 points, 1645, 2025, the age of 1435 hours and “12 m” in 7.5, “endocervical swab” in 7. “2:35pm”, “8:15am” and “10:05pm” have no room even at 6 points: their boxes say “See (a)”, “See (b)” and “See (c)”, and the times stand on the page “Continued answers”. The original page does not say this on the screen before the print.
* A test holds this (commit 987e3b58ebf, `shouldPrintTheWholeTime_onTheLabRequisitionOf2010`, ten cases). It passed in the record of a run that we read, and by the coordinator's report with all 95 tests of its class.

### COR-208 · Long answers that run over the paper

* The difference to COR-174: there a box has a size, and what does not fit was cut or missing. Here the print list has only the point where an answer begins, so the answer runs on.
* How the places were counted: a program puts an answer of usual length into every place of the paper of a new form and measures the free paper around it, up to the next printed letter, line or answer. All numbers for the new forms are by the report of its author. We read its result files and added the numbers up again.
* Before (packages of 22 December 2026, 17:43 UTC, a64546f, newer than the published ones): 693 of 7,394 places on the papers of the 61 new forms were wider than the free paper. In 86 of them (`bc-ar-2020` not counted) even a short answer touched a letter or a line, because the place began there.
* The same places in the original programs: 581 of the 693, in 15 forms, have no width in the original print lists. We counted the places without a width in the lists of these forms: they are the same in original CARLOS, OSCAR 19 and OSCAR Pro, except in the growth charts 0 to 36 months and in mental health form 14, where a few places differ. The other 112 have a width in the original, or were not compared one by one (all 49 of `bc-ar-2020`).

| Form | Too wide in the new form before | of these without a width in the original |
| --- | --- | --- |
| `bc-ar-2007` | 101 | 101 |
| `bc-newborn` | 95 | 88 |
| `bc-ar` | 93 | 90 |
| `bc-newborn-2008` | 80 | 80 |
| `bc-ar-2012` | 71 | 67 |
| `bc-ar-2020` | 49 | not compared |
| `growth-0-36m` | 46 | 46, which only begin on the printed line |
| `rourke-2006` | 43 | 11 |
| `bc-labourbirth` | 40 | 37 |
| `bc-birth-sum-2008` | 34 | 33 |
| `mental-health-form1` | 10 | 10 |
| `mental-health-form42` | 9 | 9 |
| `rourke-2017` | 8 | 0 |
| `lab-req-2007` | 5 | 5 |
| `lab-req-2010` | 4 | 0 |
| `mental-health-form14` | 2 | 2 |
| `health-passport` | 1 | 1 |
| `position-hazard` | 1 | 1 |
| `rourke-2020` | 1 | 0 |

* Seen on paper: we looked at the BC labour and birth summary 2008, printed with long made-up answers in OSCAR 19 (Stable 2026 build 5040) and in original CARLOS, both BC. In both, city, province and postal code run into each other, and “Other” in the first line of section 2 covers the word “Indication”. In OSCAR 19 we also saw the numbers for G, T, P, A and L over their letters, still legible, and the Apgar at 10 minutes in the weight. “Other” and “Indication” in the second line stand on top of each other; that is COR-49. No other form was printed for this. For the other places the print lists say what happens, and nobody saw each of them on paper.
* Not a fault there: the comments on labour and birth and the maternal position stand on free paper, also with 20 letters.
* Source: The paper of the form itself: two answers in one place, or an answer over a printed word, cannot be read.
* New form: the letters get smaller, down to 6 points. What still has no room goes in full to the added page (`reports.json` of the packages, package commit c297a1b and later ones, not published yet). By the report, a check of the papers of all 61 forms on 22 December 2026 found no place left without a written reason. The reasons stand in `reports/box-reasons.json`: 14 for 11 forms, for example a date on the BC antenatal record 2007 that begins on the free paper before its row.
* Left like this on purpose, with an answer that a clinician can really give:
  * Letters below 6 points: height with a decimal (162.5) 5.75 points and body mass index with two decimals 5 points on `bc-ar`; urine “++++” and a week with days 5 points, and “38 weeks” of the ultrasound 5.75 points, on `bc-ar-2012`; the two longest words for the type of delivery 5.25 points on both; gestational age written “38w+4” 5.5 points on both labour and birth summaries (“38+4” has 7.25).
  * On the added page: a cord of 100 cm or more with a decimal on `bc-newborn-2008`.
* The original pages stay as they are. The print program of this pull request keeps such an answer on the sheet: one that would leave the paper at the right edge gets smaller or goes to the added page (COR-174). It does not look at the words and answers beside it.

### COR-183 · Pages that are printed by the browser: only the visible part of a box

* These pages have no print program of their own. The button calls `window.print()`, and the browser draws each box as it stands on the page, with the part of the text that is visible.
* Perimenopausal: a style for paper, `print.css`, narrows the page (`width: 300pt`; the file is the same in OSCAR 19 and OSCAR Pro, 37; original CARLOS 29). It is linked in `formperimenopausal.jsp`, OSCAR 19 52, OSCAR Pro 53, original CARLOS 63. The boxes of the flow sheet do not get that narrow: a second reviewer measured the table on paper with about 449 points in OSCAR 19 and 387 in original CARLOS. The flow sheet: OSCAR 19 801–942, original CARLOS 817–970. The dosages of four medicines: OSCAR 19 714–731, original CARLOS 728–745.
* Two minute walk, `Q2time1` and `Q2time2`: `form2minwalk.jsp`, OSCAR 19 242 and 249, OSCAR Pro 243 and 250, original CARLOS 255 and 264. The box shows 10 characters, and the record takes 255.
* Heart failure: `ervisits1` to `3` (4 characters visible, 20 possible) and `challenge1` to `3` (30 and 60), OSCAR 19 `formchf.jsp` 1028–1031 and 1145–1148. `adfv2`: heart sounds and neurological examination, OSCAR 19 `formadfv2.jsp` 587 and 610, original CARLOS 601 and 624; only the last letters were lost.
* Source: The program contradicts itself: the record and the screen have the whole answer.
* How it was checked: a second reviewer ran the forms with made-up patients in OSCAR 19 (Stable 2026 build 5040) and in original CARLOS (d09ece3da). A script of ours compared each typed text with the words of the PDF file. We looked at the pictures of the perimenopausal flow sheet of both programs. OSCAR Pro was read, not run.
* No text was lost in the browser prints of ten other forms, but only short texts were tried: `alpha`, `grip-strength`, `immunallergies`, `internet-access`, `letterhead`, `mmse`, `pall-care`, `falls-history`, `risk-assessment` and `treatment-preference`.
* New behaviour: engine commits 6456a00922c and 2d40b0224c1, in the pull request. There is a test in a browser, “prints a long answer in full, also on a page that is not open and in a field that is narrower on paper”. We read it and did not run it.

### COR-113 · BC newborn record 2008: “Yes” and “No” on paper

* `bcNB2008PrintCfgPg1.txt` 126–137 puts each `…Yes` at 197 and each `…No` at 214. On the paper `bcNewBorn2008pg1.pdf` 197 is the box under “No” and 214 the box under “Yes”. The print list and the paper are the same files in all three programs (compared by checksum).
* On the screen “Yes” stands before “No”, and the names of the boxes agree with it: OSCAR 19 `formBCNewBorn2008pg1.jsp` 999–1031, OSCAR Pro 1001–1033, original CARLOS 1421 and following.
* Source: The headings of the paper itself. The differences register has this as N01. By its note the Stable 2026 server printed two sets of answers in the wrong columns.
* How it was checked: Lines opened. The places were laid over the paper and looked at. The print was also made again outside the program, with made-up answers: the drawing lines of `FrmPDFServlet.java` with the original print list, the original paper and the PDF library of build 5040. The program itself was not run for this. “Macerated: Yes” came out under “No”, and “IUGR: No” under “Yes”. Later, on 22 December 2026, original CARLOS was run in a browser, BC, with a made-up patient: all six answers were entered on the screen and printed. All six came out in the other box on the paper. **OSCAR 19 (Stable 2026 build 5040) was run in the same way on the same day, with the same result.** We looked at both papers side by side.
* New form: printed with the same stored answers, all six stand in their own boxes. We looked at the three papers side by side, and at the two stored rows.
* Original page of CARLOS: corrected in this pull request with commit f538ba6759b. It was corrected on 20 December 2026, before the owner was asked: the twelve places of the print list have changed sides. Lines read. A test looks at the original paper too (968f858f8ee, `FrmPDFServletWholeAnswersUnitTest`).

### COR-149 · BC antenatal record 2020: words left out on paper

* The box for the type of an earlier birth is 25 points wide and 13 high, with letters of 6 points: `BCAR2020_pg1.jrxml`, OSCAR 19 973–979, original CARLOS 643–647. The box for the education: OSCAR 19 404–410, original CARLOS 380–387. A text is cut where the box ends. The choices are a fixed list on the page, OSCAR 19 `formBCAR2020pg1.jsp` 912–914.
* Source: The saved record and the screen have the whole answer.
* How it was checked: We printed the original template of each program outside of the program, with made-up answers and with the library that belongs to it (JasperReports 7.1.0 for original CARLOS, 6.20.6 for OSCAR 19 and OSCAR Pro). All three gave the same. “C-section” came out as “C-”, “Vacuum and Forceps” as “Vacuum”, “Forceps Trial and C-section” as “Forceps”; “Trade or other certificate/ diploma (not Bachelors)” lost its last word. “SVD” and “Undergraduate university degree(s)” were complete.
* Run in OSCAR 19 (Stable 2026 build 5040) by a second reviewer with a made-up patient and 40 capital letters in each box. We read the stored answers and the PDF file. Stored and shown again whole: “FAKE PENICILLIN, SULFA, LATEX: HIVES NOW” and “FAKE LABETALOL 100MG BID, INSULIN 10U HS”. On paper: “FAKE PENICILLIN, SULFA, LATEX:” and “FAKE LABETALOL 100MG BID, INSULIN”. The boxes: `BCAR2020_pg1.jrxml`, OSCAR 19 665 and 682, 152 points wide and 13 high; original CARLOS 510 and 518. Original CARLOS was not run for these two boxes.
* New behaviour: commit dec56a86f. By the report of its author the tests with every choice of both lists and with overlong texts passed, and a print without a long text has its words at the same places, except the rows of the five earlier births, which moved by half a point, and one comment. Run against the old program, 11 of the 18 new tests fail, also by this report. We did not run them.
* **For the reviewer:** 6 points are hard to read, see COR-120.
* New form, type of a birth: package commit 00c3a95. The box says “See comment”, and the comment begins with the whole words, for example “Forceps Trial and C-section. FAKE comment” (`reports.json`). We ran `bc-ar-2020.test.js` in Node without a browser, 33 of 33 passed; two of the tests are for this row. The paper itself was not looked at.

### COR-114 · BC newborn record, edition before 2008: printed page 3

* Page 3 prints with `bcnb2PrintCfgPg2.txt` (OSCAR 19 `formbcnewbornpg3.jsp` 84–93). That list names 28 boxes of page 2: `pg2_formDate` (25), `pg2_11Date1` to `pg2_11List13` (35–60) and `pg2_Signature` (127). It is the same file as the list of page 2, `bcnb2PrintCfgPg1.txt`. The page itself stores `pg3_formDate`, `pg3_11…` and `pg3_Signature`.
* The print program first reads the whole saved record and then adds what is on the page (OSCAR 19 `FrmPDFServlet.java` 299–323). So the saved date, notes and signature of page 2 appear. The print list and the paper are the same files in all three programs (compared by checksum).
* Source: The boxes of the page. The differences register has this as N05.
* How it was checked: Lines opened. The print was also made again outside the program, with made-up answers: the drawing lines of `FrmPDFServlet.java` with the original print list, the original paper and the PDF library of build 5040. The program itself was not run for this. With different texts for the two pages, only those of page 2 were on the paper. Later, on 22 December 2026, original CARLOS was run in a browser, BC, with a made-up patient: “Print” on page 3 printed the date, the date of the note and the notes of page 2. **OSCAR 19 (Stable 2026 build 5040) was run in the same way on the same day, with the same result.** We looked at both papers side by side. The notes of page 3 are in the record and on none of the papers.
* New form: printed from the same record, page 3 has its own date and notes, and page 2 has its own. No signature was entered in these runs. That it comes from page 2 too was only read.
* Original page of CARLOS: corrected in this pull request with commit 61344921d80. It was corrected on 19 December 2026, before the owner was asked: the print list takes the names of page 3. Lines read. A test looks at the original paper too (968f858f8ee).

### COR-154 · Lab requisition, oldest edition: health number that does not fit

* The column is `formLabReq.healthNumber varchar(10)`: OSCAR 19 `oscarinit.sql` 6600, OSCAR Pro 3557, original CARLOS `V1__baseline_schema.sql` 5281. No later script of CARLOS widens it. The editions 2007 and 2010 have 20.
* The page sends the whole number in a hidden box, `formlabreq.jsp` OSCAR 19 437–438, OSCAR Pro 439–440, and what the page sends replaces the record in the first print: `FrmPDFServlet.java` OSCAR 19 319–323, OSCAR Pro from 342, original CARLOS 441–444. A later print and a reopened order have only what the column kept.
* Source: The number in the patient's chart, and the first print of the same order.
* How it was checked: Lines opened, not run. A database that is not strict cuts the text; a strict one refuses the save. New form: package `lab-req`, `behaviour.json`, the number is cut to the width of the column (read). A second reviewer ran it with a made-up number of 12 characters: 10 on the page and on the paper.
* The rule was decided on 22 December 2026 for all forms and for health numbers, practitioner numbers, chart numbers and telephone numbers.
* The first part is built: the engine refuses a form that cuts a number that names a person (commit 944cb0fbe39, in this pull request). The newer packages of all three requisitions leave the box empty and name the number. Their tests passed when we ran them in Node. The wider column is a step of the database (`V1.0.59.108`, engine commit fecd07ffdc4, in this pull request; read, not run by us). The package was made again for the wider column on 22 December 2026 and takes 20 characters (`form.json`, read; not published yet).

### COR-198 · Name of the patient that does not fit

**(a) Surname and given name, 30 characters each**

* Columns `c_surname` and `c_givenName varchar(30)`, original CARLOS `V1.0.1__bc_schema.sql` 141–142 (`formBCAR`), 842–843 (`formBCAR2007`), 1663–1664 (`formBCAR2012`) and 2513–2514 (`formBCBirthSumMo`), `V1.0.6__restore_live_legacy_bc_tables_and_reference_data.sql` 183 (`formBCBirthSumMo2008`), 392 (`formBCClientChartChecklist`) and 923 (`formBCNewBorn`). `motherSurname` and `motherFirstname varchar(30)`: `V1__baseline_schema.sql` 6300–6301 (`formRhImmuneGlobulin`, both provinces). All of them were also read in the test databases.
* The chart: `V1.0.59.8.1__cds_import_ledger.sql` 500 and 515 made last and first name in `demographic` longer, from 30 to 50. The forms were not changed with it.
* OSCAR 19 and OSCAR Pro do not have (a): their chart has 30 characters too (`oscarinit.sql` 2669–2670 and 511–512).
* The page fills in the whole name. `maxlength="30"` of the box limits only what somebody types. In `formbcar2012pg1.jsp` 1298 the box of the surname is `readonly`.
* Source: The patient's chart.
* How it was checked: Lines opened and the columns read in the test databases, not run. A database that is not strict cuts the text; a strict one refuses the save. The packages of CARLOS for Debian set the first kind (`60-carlos-emr.cnf` 43).
* New form: `maxLength` is 30 in the eight packages (`form.json`, read). The engine shows the whole name with the message `notice.chartTooLong`: “Shorten it before you save.” (`RecordOpener.java`, read.) We did not run it.
* More room: decided on 22 December 2026. Migration `V1.0.59.111`, 30 becomes 50, engine commits 9e6dce42a4f, c448fb1e7a6, c2d8d673300, 818eee2a1d5 and 622bbe41b57, in this pull request now. By its author's report it ran on new databases for both provinces, and `ChartCopyColumnsIntegrationTest` passed in both, 18 of 18 in each (see COR-197).
* New form since package commit 04b6fbc, not published yet: `maxLength` is 50. We ran `longest-chart.test.js` in Node: a made-up patient, clinician and clinic fill every column of the chart, and each new form that copies something from there takes it whole. All 68 tests passed (62 and 6 for the Rourke forms; since package commit 508e5ec also the longest name in the list of physicians). Three forms have named exceptions: the WorkSafeBC report, whose boxes have the length that the claim allows, five boxes of `invoice`, and the name in `rourke-2017`. There the form says that the text is too long.

**(b) Last and first name together**

* Columns with 60 characters: `formAdfV2.c_patientname`, `formAlpha.pName`, `formchf.pName`, `formMentalHealth.c_pName`, `formMentalHealthForm1.clientName`, `formMentalHealthForm14.clientName`, `formCounseling.p_name`, `formConsult.p_name` (`letterhead`), `pg1_moName` in `formBCAR`, `formBCAR2007` and `formBCAR2012`, `c_pName` in `formRourke2006`, `formRourke2009` and `formRourke2017`. With 70: `formBCNewBorn2008.MothersName`. With 80: `formBCNewBorn.c_motherName` and `formGrowth0_36.patientName`. Read in the test databases of original CARLOS. `formInvoice.patientName` has 80 too (`V1.0.59.102__preserve_optional_invoice_history.sql`).
* The program joins both names, for example `FrmAdfV2Record.java` OSCAR 19 43, original CARLOS 66; `FrmchfRecord.java` original CARLOS 52; `formbcarpg1.jsp` OSCAR 19 716, original CARLOS 775. The most is 50 + 2 + 50 characters in CARLOS and 30 + 2 + 30 in OSCAR 19 and OSCAR Pro.
* OSCAR 19 has no such limit in both newborn records: there the two columns are `tinytext` (read in its test database).
* New form: the name is shortened with the message `notice.chartCut` in `adfv2`, `chf`, `mental-health`, `mental-health-form1`, `mental-health-form14`, `rourke-2006`, `rourke-2009` and `rourke-2017`, where the box cannot be edited (`form.json` and `behaviour.json`, read; the packages published until now). In the others it is shown whole, as under (a). `alpha` keeps the name only for the folded details; there it is shortened without a message (`storage.json`, read).
* More room: the same migration makes these columns 102 characters long. In `formCounseling` and `formRourke2009` the name gets 175, because the page adds the alias of the patient in brackets (D56). Two stay as they are: `formInvoice.patientName` and `formRourke2017.c_pName`, because the import of OSCAR 19 data copies these tables only between columns of the same type, and a longer column would stop it. In these two the message stays.
* The room of a whole row was measured on MariaDB 11.8 by the author of the migration: names with letters of one or two bytes fit as before. A few large BC tables cannot hold a record in which every box is full; that was so before.

**(c) Other texts of the chart, the clinic and the clinicians**

* Columns, the same in OSCAR 19 (its files for the database) and in original CARLOS (test databases): `formMentalHealth.c_referredBy varchar(30)`, `cl_name varchar(60)` in `formConsult` and `formCounseling`, `doc_name` and `t_name varchar(60)` and `t_address1 varchar(170)` in `formConsult`, `formBPMH.familyDrName varchar(55)`. `c_city varchar(60)` and `c_postal varchar(8)` in the six BC forms of (a) for pregnancy and birth, `c_city varchar(70)` in `formBCNewBorn2008`, `motherCity varchar(60)` in `formRhImmuneGlobulin`.
* What is longer: a clinician has 30 characters each for last and first name, a specialist 32 each and 255 for the address, the clinic 100 for its name. The city has 80 in the chart of CARLOS and 50 in OSCAR 19, the postal code 9 in CARLOS and in OSCAR 19.
* “Referred by” is “last name, first name” of the provider: `FrmMentalHealthRecord.java`, original CARLOS 94–99, OSCAR 19 95. “Dr.” with first and last name in the letter: `FrmConsultantRecord.java`, original CARLOS 95 and 106–110.
* Source: The entries of the clinic and of the clinicians, and the chart.
* How it was checked: Lines opened and the columns read, not run.
* Name from the list: the boxes for the physician or midwife, `pg1_priCare` in the three antenatal records and `c_phyMid` in `formBCAR`, both birth summaries and the newborn record before 2008 open a list that writes “first name last name” into the box, `formbcarpg1namepopup.jsp` original CARLOS 101, OSCAR 19 97, OSCAR Pro 99. With 30 characters each this makes 61. The columns have 60, and so has `formCounseling.doc_name`.
* More room: the same migration: “Referred by” 62, name of the clinic 100, writer 65 (`letterhead`) and 61 (`counseling`), physician or midwife 61, specialist 69 and address 255, family doctor 202, city 80, postal code 9. In all it changes 64 columns of 22 tables; 25 of them, in 14 tables, exist in Ontario too. One table has no new form (`formDischargeSummary`). We compared its author's list with the file and with the columns of the test databases.
* These stay shorter: name, second address line and health number in `formInvoice` and the name in `formRourke2017` (the import, see (b)); the WorkSafeBC report, whose columns have the width of the claim; the name in `formBCClientChartChecklist`, and name and first address line of the recipient in `formCounseling`, which no program fills. The reasons stand in `database/mysql/migration/README.md`.
* The migrations change no saved value. By the report of their author both were run with the final files over filled databases, with the connection cut in the middle of `V1.0.59.111`. After the repair and the second start everything was there: 4,916 rows for BC and 3,280 for Ontario were byte for byte the same, and no migration had failed.
* New form: the boxes have the length of their columns (`form.json` of the packages after 508e5ec, compared by script for all 59 columns that are a box with a limit). `bpmh` has no limit of its own for the family doctor.

### COR-197 · Lab requisitions: names, postal codes and name of the clinic that do not fit

* Columns in all three editions: `patientName varchar(40)`, `provName` and `reqProvName varchar(60)`. `formLabReq`: `patientPC` and `clinicPC varchar(7)`. `formLabReq07` and `formLabReq10`: `patientLastName` and `patientFirstName varchar(40)`, `clinicName varchar(60)`, `clinicPC varchar(10)`. OSCAR 19 `oscarinit.sql` 6590–6611 and `oscarinit_on.sql` 1512–1609 and 2869–2966; OSCAR Pro `oscarinit.sql` 3547–3568 and `oscarinit_on.sql` 1547–1644 and 2904–3001. Original CARLOS has the same lengths, read in the test databases.
* What is longer: the chart of CARLOS has 50 characters each for last and first name and 9 for the postal code, the chart of OSCAR 19 has 30, 30 and 9. A clinician has 30 and 30, the clinic 100 for its name and 15 for the postal code. So a last or a first name alone is too long only in CARLOS; both together, and the name of the clinic, can be too long in OSCAR 19 too.
* The name is “last name, first name”: `FrmLabReqRecord.java` OSCAR 19 52, original CARLOS 58; `FrmLabReq07Record.java` 77 and 71; `FrmLabReq10Record.java` 67 and 66. The 2010 edition puts “MRP: ” before the name of the patient's own clinician (147 and 144), so this text can have 67 characters.
* The first print takes what the page sends, a later one what the record kept, as in COR-154.
* Source: The chart, and the first print of the same order.
* How it was checked: Lines opened and the columns read in the test databases, not run. A database that is not strict cuts the text; a strict one refuses the save.
* New form, published until now: `maxLength` is the old length and the texts are shortened to it (`form.json` and `behaviour.json` of the three packages, read). The message is `notice.chartCut` of the engine.
* New form since package commit 04b6fbc, not published yet: it has the new lengths. We ran its tests in Node with a made-up patient, clinician and clinic whose texts fill every column of the chart (`longest-chart.test.js`): in the three requisitions no text is shortened. Their other tests passed too (29, 42 and 53).
* More room: migration `V1.0.59.110`, the same as for COR-195. Name of the patient 102, last and first name 50, names of the clinicians 62, postal code of the patient 9 (`formLabReq`), of the clinic 15, name of the clinic 100. Engine commits cd83f9ee25e, a8cd82806d0 and 622bbe41b57, in this pull request now; by its author's report `ChartCopyColumnsIntegrationTest`, the test for both migrations, passed in the databases of both provinces: 18 of 18 in Ontario and 18 of 18 in BC (23 December 2026, 02:04 and 01:01 UTC, MariaDB 11.8.8), also with the rights of the account that the packaged program uses. MariaDB 11.4 was not tested. For the run over filled databases that was interrupted see COR-198. In the 2010 edition the name with “MRP: ” gets 67.
* What stays cut: the name of the clinician can come from the setting `lab_req_provider`, which has no limit. A name of more than 62 characters is shortened, and the form says so.
* `formLabReq` is in CARLOS in both provinces, the other two tables only in Ontario.
* On the paper of the new form: by its author's report a last and a first name of 50 characters each have room on the sheets of 2007 and 2010. In the oldest edition a whole name of 102 characters does not fit into its box. The box then says “See (b) on the added page”, and the added page has the whole name (state a64546f of the packages). We did not look at this paper.

### COR-201 · Lab requisition 2007: ten answers without a place in the record

* The columns `copy2clinician`, `copyLname`, `copyFname`, `copyAddress`, `psa_free`, `psa_total`, `psa_insured`, `psa_uninsured`, `fobt_CCC` and `fobt_nonCCC` are missing in every file that makes `formLabReq07` in a new database. We compared by script: OSCAR 19 `oscarinit_on.sql` 1495, `release/OscarON15.sql` 24233 and `release/OscarON19.sql` 11645; OSCAR Pro `oscarinit_on.sql` 1530 and `oscar.sql` 82761; original CARLOS `V1.0.1__on_schema.sql` 308. The table of the 2010 edition has all ten in the same files.
* Only updates add them: OSCAR 19 `update-2008-04-22.sql` (stool test), `update-2009-01-14.sql` (PSA) and `update-2009-01-26.sql` (second clinician). How many clinics have the short table is not known.
* The test databases for Ontario of OSCAR 19 and of original CARLOS have the short table with 121 columns (read).
* The page has the boxes: OSCAR 19 `formlabreq07.jsp` 424–431, 1047–1057 and 1155–1159; original CARLOS 441, 1135–1146 and 1278–1282. The program goes through the columns of the table and passes over an answer without a column (`FrmRecordHelp.java` OSCAR 19 145–153).
* The paper has places for all ten (`labReqPrint07.txt` 21–24, 126–129, 144 and 145). The print program reads the saved order first and then adds what stands on the page (OSCAR 19 `FrmPDFServlet.java` 299–323), so the first print has them.
* Source: The page and the paper ask for these answers, and the 2010 edition keeps them.
* How it was checked: Lines opened and columns read. A second reviewer ran OSCAR 19 with a new Ontario database and a made-up order. We compared the words of his two papers. The first, printed before the save, has the name and address of the second clinician and the marks for total PSA, free PSA, insured and the stool test (CCC). After saving and opening the order again, the boxes were empty, and the second paper has none of them. No message came, by his report. The same was done in original CARLOS (1f6b9fb1c55) with a new Ontario database. By the result file the first paper has the name and address of the second clinician. After opening the order again the boxes that were filled before were empty, and the second paper has neither the name nor the address. “Uninsured” and “non-CCC” were not part of either run.
* Correction: the migration `V1.0.59.101__preserve_labreq07_order_fields.sql` for Ontario, in this pull request (commits c5130ca634e and ef28f8c4dbb). It also gives the three texts more room where an old update had made them short. British Columbia has no table for this form. The new form has the ten answers in its record and on its paper (`form.json` and `reports.json`, read).
* The import from OSCAR 19 can bring only what the old table has.

### COR-195 · Lab requisition, oldest edition, and mental health: address that does not fit

* Columns: `formLabReq` has `patientAddress varchar(20)`, `patientCity varchar(20)` and `province varchar(15)`, OSCAR 19 `oscarinit.sql` 6604–6610, OSCAR Pro 3561–3567, original CARLOS `V1__baseline_schema.sql` 5285–5291. The chart has room for 60, 50 (CARLOS 80) and 20. The editions 2007 and 2010 have 60 and 40; there only a very long city is concerned. For the clinic `formLabReq` has `clinicAddress varchar(30)` and `clinicCity varchar(20)` (OSCAR 19 6592–6593, OSCAR Pro 3549–3550), and the entry of the clinic has 60 and 40. `formLabReq10` has `clinicAddress varchar(100)` and `clinicCity varchar(40)`. When a program is chosen as the sender, its address goes into the first one, and the entry of a program has room for 255 (`formlabreq10.jsp` original CARLOS 351 and 381, OSCAR 19 352 and 384). The second one takes city and province of the clinic, each up to 40. `formMentalHealth.c_address varchar(80)`: OSCAR 19 7100, OSCAR Pro 3666, original CARLOS 5773.
* Lab requisition: the page sends the whole texts in hidden boxes, `formlabreq.jsp` OSCAR 19 441–460, original CARLOS 458–477, and what the page sends replaces the record in the first print, as in COR-154. A later print and a reopened order have only what the column kept.
* Mental health: `FrmMentalHealthRecord.java` joins street, city, province and postal code to one text, OSCAR 19 46, original CARLOS 52. The box on the page cannot be edited (`formmhreferral.jsp` OSCAR 19 314–315, OSCAR Pro 316–317, original CARLOS 339–340).
* Source: The address in the patient's chart, and the first print of the same order.
* How it was checked: Lines opened and the columns read in the test databases, not run. A database that is not strict cuts the text; a strict one refuses the save.
* New form: in the packages published until now the texts are shortened to the width of the column, and the paper prints the shortened text (`behaviour.json` and `reports.json` of `lab-req`, read). Since package commit 04b6fbc, not published yet, the forms take the whole address. `longest-chart.test.js` tries the longest one that the chart can hold; it passed when we ran it in Node, and so did the other tests of `mental-health` (25). The message is `notice.chartCut` of the engine (`RecordOpener.java`, read). The whole text beside the province and beside the address of the mental health forms: package commit da3951c, only on a new form. Its test is in `mental-health.test.js`; its author reports that it passed. Street and city of `lab-req`, and the city of `lab-req-2007` and `lab-req-2010`: package commit 8715e2f, tests written and not run yet.
* More room: decided on 22 December 2026, in the same way as for the health number (COR-154). Migration `V1.0.59.110`: street 60, city 80 and province 20 characters, the clinic's street 60 and city 40; the city of the patient in `formLabReq07` and `formLabReq10` 80; in `formLabReq10` the clinic's address 255 and its city 81. Engine commits cd83f9ee25e, a8cd82806d0 and 622bbe41b57, in this pull request now; by its author's report `ChartCopyColumnsIntegrationTest`, the test for both migrations, passed in the databases of both provinces: 18 of 18 in Ontario and 18 of 18 in BC (23 December 2026, 02:04 and 01:01 UTC, MariaDB 11.8.8), also with the rights of the account that the packaged program uses. MariaDB 11.4 was not tested. The packages of 04b6fbc have these lengths (`form.json`, read).
* For the run of both migrations over filled databases that was interrupted see COR-198.
* Mental health: migration `V1.0.59.111`, see COR-198: `c_address` gets 174 characters. The whole address stands in the box and in the record. The notice beside the box is still in the package, but it comes only when an address is longer than 174, and the chart cannot hold such a one (`mental-health.test.js`, run by us in Node, 25 of 25 passed).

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

### COR-185 · Best possible medication history, PDF: reason for the ninth medicine

* The boxes of the PDF template (`bpmh_template_marked.pdf`) have names with a number that begins at 0. The reason of the ninth medicine is named `drug#8.why`, all others `drugs#….why`. OSCAR 19 `PDFController.java` 285 and 574–585 finds no answer for a name that it does not know and leaves the box empty. The template of OSCAR Pro has the same name. Original CARLOS has the same template and treats `drug#` like `drugs#` (491–500).
* Source: The template itself: 16 of the 17 rows have the other name.
* How it was checked: The names of the boxes were read by script in the templates of all three programs, the lines opened. Nothing was printed.
* New form: package commit 57bef78 has a test that the reason of each of 17 medicines is printed. Run by us in Node, passed.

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
* The mark today: on a page that the browser prints, a line above the form, “Not saved. This form is not in the chart.” or “Contains answers that are not saved.”; on a PDF, “UNSAVED ANSWERS” in pale letters across the sheet. A letter to another practice or an invoice for a payer should not leave with it, so the form asks first.
* This is different from both originals on purpose. It was decided on 22 December 2026 and holds for every form. It is no setting of a single form.
* How it was checked: Lines opened. New behaviour: engine commits f34409175a8 and aab353fbaab. Their author has browser tests for the question, for both answers and for the empty new form. We did not run them.
* A letter to somebody outside can also leave out the line with the name of the patient that the print puts on each page (engine commits b9113d025a9 and 7abadcca0f0). No form uses this yet.
* The place of the words on a PDF: decided on 22 December 2026 for every form. Until then a pale mark stood across the sheet. Built with engine commit 870fde2395f, in this pull request now. The tests of the engine passed (state 03745282a15, the run named under COR-94), and the program before this change (322fd6a970a) fails the six tests for it. We looked at two papers with unsaved answers from this state, the BC antenatal record 2012 and the BC labour and birth summary 2008. Every page has the words at its upper edge and in the line with its number, and no answer is covered. **On pages 1 to 3 of the antenatal record this line stood at the upper edge too, and the large words covered a part of it:** “Continued on page 6” and the date could not be read. On the first page of the birth summary the large words began less than two points from the edge of the paper, where a printer may leave them out; the line at the foot had them too.
* Both points are corrected with engine commit 058c57507e7, in this pull request now; 41dba1fa42a only corrects one of its tests. The large words keep clear of the line with the number, and all these words get smaller before they come nearer than 12 points to an edge of the paper, then nearer than 8, 5 and at last 2. By the report of the author, 919 of 921 tests of the print and of the compiler passed on 058c57507e7, one stopped early and one failed. The failed one is the test that 41dba1fa42a corrects. With that commit all 276 tests of the PDF print passed; we read the log of this run. The 921 were not run again, and the style check was not run. We looked at new papers with unsaved answers, all pages of the BC antenatal record 2012 and of the Ontario mental health forms 1, 14 and 42: the words cover nothing, and every line with a number can be read. The large words begin about 8 points from the edge on pages 1 to 3 of the antenatal record and about 11 on the other pages that we measured. **On page 4 of the antenatal record, a guide without answers, the line at the foot with the page number still ends 2 points from the edge, because there is no more room.** A printer may leave out its last row; the large words at the top are not affected. The statement at the foot of page 1 ends as near to the edge. The new paper of the birth summary follows in the next point.
* We looked at a new paper of the BC labour and birth summary 2008 with unsaved answers (engine state fe4b6d3a1e5). The large words end 18 points from the right edge and cover nothing, and the line at the foot has them on both pages.

### COR-159 · Two answers that exclude each other, on paper

* The original prints draw a mark for each stored answer and compare nothing. How such a record can come into being, and the lines of the pages: see “Two answers that exclude each other, addition” at the end of this page.
* Source: The form itself. Its page takes the first mark away when the second is set.
* How it was checked: Lines opened, not printed. New behaviour: engine commits 83dbfc3c3f4 (page) and fb9e157ee (PDF). The rule for the page is in the 223 tests that we ran in Node (see COR-07). For the PDF there is `PdfReportRendererUnitTest`. By the report of its author all 186 tests passed, among them `shouldPrintBothMarks_ofAChoiceThatExcludesOne`, which fails without the change. We did not run them.
* Rh immune globulin has two boxes, “Yes” and “No”, for 14 questions, and the original stores both without a word. The new form names the question: “… Yes and No are both ticked.” It refuses nothing. Package commit 3d4c684, not in a published form package yet; read there.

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
* Original page of CARLOS: not corrected in this pull request. Line 44 of the print list still has the blank (read, also in the state with the correction of COR-171 and COR-174, 968f858f8ee).
* The new print: the package test `births-paper.test.js` (package commit 4c6215c) reads the original print list and finds exactly two lines with a blank behind the last comma, this one and that of COR-172. It asks that both answers stand at the places of the list. We ran the file, and all 11 tests passed. The author also printed the form with the engine 007c94b4aba and looked at the sheet: the number stands on the line “Inserted”.
* The original page once more in a running CARLOS for BC, by the report of a tester: the 13 boxes whose line in the print list ends with a comma were filled, saved, opened again and printed. All 13 answers are in the record and on the screen; a date without a time gets “00:00” behind it. Eleven are on the paper; only this one and that of COR-172 are missing. We read the list of results and counted the 13 lines in the print list.

### COR-172 · BC labour and birth summary 2008: “Nurses present”

* The line of the print list has a blank behind its last comma, `bclb2008PrintCfgPg1.txt` 248 (`birNurPres … 8 , `), in all three programs. The program takes the blank as the text to print, as in COR-119. These two lines are the only ones of this kind in the print lists of all forms, as a second reviewer counted.
* Source: The paper has a box “Nurses present”, and the boxes above and below it are printed.
* How it was checked: a second reviewer filled every box of the form in OSCAR 19 (Stable 2026 build 5040) and in original CARLOS (d09ece3da) and printed it twice. We read the rows and the text of the PDF files: the names are stored, and they are on none of the four papers; “MD/RMs present” is on all of them.
* New behaviour: the package has the box in its print (`reports.json`). Read, not run.
* The package test `several-lines.test.js` (package commit 865ec73) asks that the paper gets all names, with room for three lines. We ran it, and it passed.
* Original page of CARLOS: not corrected in this pull request. Line 248 of the print list still has the blank (read, also in the state with the correction of COR-171 and COR-174, 968f858f8ee).
* The new print: the package test `births-paper.test.js` (package commit 4c6215c) reads the original print list and finds exactly two lines with a blank behind the last comma, this one and that of COR-119. It asks that both answers stand at the places of the list. We ran the file, and all 11 tests passed. The author also printed the form with the engine 007c94b4aba and looked at the sheet: the names stand in the box “Nurses Present”.
* The original page once more in a running CARLOS for BC, by the report of a tester: the 13 boxes whose line in the print list ends with a comma were filled, saved, opened again and printed. All 13 answers are in the record and on the screen; a date without a time gets “00:00” behind it. Eleven are on the paper; only this one and that of COR-119 are missing. We read the list of results and counted the 13 lines in the print list.

### COR-49 · BC labour and birth summary 2008: induction, “Other” and “Primary indication”

* `bclb2008PrintCfgPg1.txt` 46 and 47: both `355, 160`, the same in all three. 2003: `bclbPrintCfgPg1.txt` 39–40, 323 and 423. On the paper “Other:” ends at about 355 and “Primary Indication:” runs from about 384 to 452.
* Source: The paper bcbirthsummary2008.pdf has the caption “Primary Indication:”; the 2003 edition prints the two apart.
* How it was checked: Print maps compared in all three; the paper looked at.

### COR-50 · Mental health referral, assessment and outcome (`mental-health`)

* Comparison of the field names of `formmhreferral.jsp`, `formmhassessment.jsp` and `formmhoutcome.jsp` with their print pages: these 18 are missing in all three systems. In OSCAR Pro the phone number is also missing on the referral print.
* Source: The screen pages of the same form.
* How it was checked: Compared by script in all three; not run.
* Numbers on paper: the print page takes the line of the list with this number, OSCAR 19 `formmhreferralprint.jsp` 150–152, original CARLOS 173–179. The list has 50 places, and those after the last line are “null” (`EctFileUtil.java` 39–60). OSCAR 19 and OSCAR Pro print this word; original CARLOS prints nothing in its place (`SafeEncode.java` 89–91). For a number above 50 see COR-215. The two equal lines are 30 and 31 of `mhReferral/PsychosocialIssues.txt`; see also Q-42. New paper: read in the package, and run by a second reviewer.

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
* How it was checked: Lines opened. The print was also made again outside the program, with made-up answers: the drawing lines of `FrmPDFServlet.java` with the original print list, the original paper and the PDF library of build 5040. The city was not on the paper. Later, on 22 December 2026, page 1 was printed from both programs with a made-up patient (OSCAR 19 as Stable 2026 build 5040): the city was in the record and not on the paper. Pages 2 and 3 were not printed.

### COR-115 · BC newborn record, edition before 2008: “Deferred”

* `ar2_9Test1a` stands twice in the list, first with a cross and then with the word DEFERRED (`bcnb2PrintCfgPg1.txt` and `…Pg2.txt` 10–11). The second entry replaces the first. The box and its caption are only notes attached to the paper `bcnewborn2.pdf`, and the program does not copy such notes. The print list and the paper are the same files in all three programs (compared by checksum).
* Source: The paper as it was drawn has a box. The differences register has this as N07.
* How it was checked: Lines opened. The print was also made again outside the program, with made-up answers: the drawing lines of `FrmPDFServlet.java` with the original print list, the original paper and the PDF library of build 5040. The paper had the word and no box. Later, on 22 December 2026, both programs were run with a made-up patient (OSCAR 19 as Stable 2026 build 5040): “Deferred” was ticked and saved, and all four papers, pages 2 and 3, have the word and no box.
* New behaviour: We looked at the paper of the new form, made by the print program of the state 13e1b5313cd with made-up answers: the box and its caption are there, with a cross when the test was deferred.

### COR-53 · Growth chart 0 to 36 months, boys, head circumference: gestational age at birth

* OSCAR 19 `growthBoyHead0_36Print.txt` 5 is switched off with `#`; `growthGirlHead0_36Print.txt` 5 prints at 360,656. Original CARLOS the same, one line lower. The words “GESTATIONAL AGE AT BIRTH … WEEKS” stand at 657 (boys) and 660 (girls).
* OSCAR Pro is not affected: it uses another chart without this line. The finding had named OSCAR Pro too.
* Source: The paper itself and the girls' sheet.
* How it was checked: Files opened in all three, text positions measured, the sheet of OSCAR Pro looked at.

### COR-213 · Growth charts, date of birth on paper

* The print takes its texts from a list for each sheet. In OSCAR 19 none of the eight lists has a line for `dateOfBirth` (`growthBoyLength0_36Print.txt`, `growthChartBoyPrint.txt` and the other six in `oscar/form/prop`). In original CARLOS all eight have it, as the first line. The record itself has the date in both programs.
* OSCAR Pro: the four lists for 2 to 19 years have the line, those for 0 to 36 months do not. Not run.
* A second reviewer printed the form 0 to 36 months for a boy in OSCAR 19 (Stable 2026 build 5040) and in original CARLOS (1f6b9fb1c55), both BC, with a made-up patient. We read the words of both papers: “DOB:” is there in both, and only the paper of CARLOS has the date.
* Source: the sheet has a line for the date of birth.
* New form: the date comes from the chart (`reports.json`, read). Since package commit 8a8cb13, not published yet, a test looks for it on every sheet of both forms, also when the chart has only the year (read; it passed at once by its author's report).

### COR-214 · Growth charts, printing a text that is no number

* `Float.parseFloat` reads the age and the value of each row without a check: `FrmPdfGraphicGrowthChart.java` OSCAR 19 and OSCAR Pro 23–24 and 47, original CARLOS 46–47. A text such as “3.4kg” stops the whole print.
* What the page checks before it saves or prints (`checkAllDates`): 0 to 36 months, only the ages, in both programs (`formGrowth0_36.jsp` OSCAR 19 165, original CARLOS 176). 2 to 19 years: age, stature and index, in original CARLOS the weight too (`formGrowthChart.jsp` OSCAR 19 190, original CARLOS 209).
* A second reviewer ran the form 0 to 36 months in both programs, BC, with letters in the boxes for weight, length and head circumference: the text was saved and shown again, and both print buttons gave error 500. The same happened in original CARLOS with “3.4kg” as weight. We read the result files. In original CARLOS a visit with three ordinary measurements was printed with all values and points.
* Source: The page takes the text, and then nobody can print the record.
* New form: `ChartPlot.java` lists a point that it cannot draw, with its row and its text (state 2598aadb9fa, read). The tests of the packages say what stops a save or a print and what is only a warning (`growth-0-36m.test.js`, `growth-charts.test.js`). Warning on the screen, 0 to 36 months: package commit a39f175, tests also c47412e: “3.4kg in Weight (kg) row 7 is no weight in kilograms. It is saved as typed, but the chart cannot show it.” The same for a length and a head circumference, and for “3,4”, “-1” and “0”. A saved record gives no warning for a text that was already there. We read the change and its tests, and ran neither them nor a print; the second reviewer will look at the print.
* Original page of CARLOS for 0 to 36 months: not corrected. The owner has been asked (23 December 2026).

### COR-215 · Mental health referral, assessment and outcome: print with a number above 50

* The print page takes the line of the list by its number, without a look at how many lines there are, for example `rps[Integer.parseInt(…) - 1]`. The program reads a list into 50 places (`EctFileUtil.java` 40–56). A number above 50 asks for a place that does not exist, and the whole page stops. Original CARLOS: `formmhreferralprint.jsp` 159–221, `formmhassessmentprint.jsp` 155–203 and `formmhoutcomeprint.jsp` 153–201. OSCAR 19: 142–176, 142–168 and 141–167. OSCAR Pro: 144–178, 144–170 and 143–169.
* The page of the form checks only that the text is a number (`formmhreferral.jsp`, original CARLOS 198 and following). The lists have 6 to 35 lines.
* By the source the number 0 stops the print too. This was not run.
* A second reviewer saw error 500 on all three prints in a running CARLOS, BC, state 3540b99ee51. This is by report: the result files were made again later with numbers of the lists. The three print pages are the same as in original CARLOS d09ece3da, but for one line in the header. OSCAR 19 and OSCAR Pro were not run.
* Source: The page takes the number, and then nobody can print the record.
* New form: `reports.json` prints the number with the words “(this number is not in the list)” (read).
* Original pages of CARLOS: not corrected. The owner has not been asked about them yet (23 December 2026).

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
* New behaviour: engine commits 6acfc813a3d (page printed from the browser) and 74cf27fe989 (PDF), both in this pull request. The maker of the print program ran it over the 26 packages with a print file, with an empty and a full record, with a long statement of three sentences and with a short one (state 13e1b5313cd). We read the log of this run and looked at PDFs of four forms: every sheet had its number and the day of printing. The print from the browser was not looked at.
* Decided for the building: the statement is broken into lines. OSCAR 19 writes it in one line. The statement that CARLOS is delivered with has 531 characters. In the 6 point type of the footer it is about 1,380 points long, and a Letter page is 612 points wide, so in one line more than half of it would be lost. CARLOS already breaks it for laboratory results, `LabPDFCreator.java` 200, but there the page leaves room for the footer.
* Decided later for sheets without room: whole sentences from the beginning, in letters of at least 4.5 points; the whole statement on an added page only if there is one anyway, because an order has to stay one page; “Confidential” if not even one sentence has room. Built with engine commit 870fde2395f, in this pull request now. Its author ran the tests of the engine on the joined state 03745282a15, and we read the log: 1051 tests, 1050 passed, none failed. One did not count, because it waits for published form packages. The program before this change (322fd6a970a) fails the three tests for it; we read that log too. We looked at one paper, the BC antenatal record 2012 with a long statement: pages 1 to 3 have its first sentence and “Complete statement on page 6”, and page 6 has all of it. The line can be read and covers nothing, but it stands very near the title of the form. By the report of its author two sheets say only “Confidential”: pages 2 and 3 of the BC newborn record, edition before 2008 (`bc-newborn`). All other sheets have at least the first whole sentence, see the last point of this section.
* Sheets without room for the whole long statement: 20 sheets of ten forms, with the free height at the foot. The number of the page and the date are on all of them. With the short statement none is missing.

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
* An answer that several sheets show and that fits on none of them is listed once on the added page, with one letter (engine commit 058c57507e7, in this pull request now). In the state 03745282a15 it was listed once for each sheet. Read in the source; its test is in the run of 276 tests named under COR-152. Not looked at on paper.
* Measured on all sheets, engine state 1a7a080769d, in this pull request now: its author made empty prints of the 28 forms that have a PDF, in every choice of pages, with the statement that CARLOS is delivered with. 111 prints with 194 pages were made; 60 more were refused, as they should be, because the prints were empty: 56 growth charts without a value, and four choices of the BC antenatal records 2007 and 2012 that exist only when there are additional visits. We read the text of all 111 PDFs again: 158 pages have the whole statement, 30 its first whole sentences, and 6 only “Confidential”. These 36 pages are the 20 sheets of the table above, some of them printed in several choices. Every page has its number.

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

### COR-206 · Annual exam V2: numbers of the headings

* Page for men, original CARLOS: `formannualmaleV2.jsp` 1305 and 1431 take the captions of the page for women, “7. Colorectal CA:” and “9.Immunization” (`oscarResources_en.properties` 11882 and 11900). The two headings between them have fixed numbers, “6. Prostate Cancer:” (1356) and “7. Elderly:” (1403). OSCAR 19 has 5, 6, 7 and 8 (1242, 1292, 1335 and 1361), OSCAR Pro the same.
* Page for women, original CARLOS: the caption of the mammogram is “Mammographie”, “Mammografia” and “Mamografia” (`oscarResources_fr.properties` 11964, `_pl` 10568, `_pt_BR` 10829). The headings before and after it have the numbers 5 and 7. English and Spanish have “6.Mammogram:”.
* Source: The page itself, its numbers do not follow each other; for men also OSCAR 19.
* How it was checked: Lines opened, not run. The captions of both pages were read by script in all five languages.
* New form: the published package (carlos-forms ee2c307) has 1 to 8 for men in all languages. The number 6 in French, Polish and Portuguese comes with package commit dbee6fd, not published yet. The package test `annual-v2.test.js` asks for the numbers of both pages in every language; we ran the file, 45 of 45 passed.
* The first edition (`annual`) has no numbers at its headings, by its author's report. The names of three headings stand in English in the other languages (“Obesity”, for men also “Prostate Cancer” and “Elderly”), as in original CARLOS.
* Original pages of CARLOS: not corrected in this pull request.

### COR-74 · BC antenatal record, editions before 2020: preferred language

* OSCAR 19 `formbcarpg1.jsp` 410, `formbcar2007pg1.jsp` 564, `formbcar2012pg1.jsp` 572; original CARLOS 466, 660 and 742; OSCAR Pro 412, 566 and 574. 2020 edition: OSCAR 19 `formBCAR2020pg1.jsp` 346 “Hindi”.
* Source: The 2020 edition of the same record.
* How it was checked: Lines opened in all three.

### COR-176 · “VIEW PAGE:”

* Missing: the cause is the one of COR-175, original CARLOS `formbcar2007pg2.jsp` 1165. The page is opened for reading by “View: AR2 (pg.1)” on page 1. In the BC newborn record before 2008 the notice is missing too (pages 1 to 3: 470, 503 and 500), but the links to a page for reading are switched off there, in OSCAR 19 as well.
* Shown always: original CARLOS writes the words without asking whether the page is open for reading: `formbcbirthsummo.jsp` 537, `formchppg1.jsp` 553, `formchppg2.jsp` 530 and `formimmunallergy.jsp` 338. OSCAR 19 asks first: 505, 520, 498 and 331.
* Source: OSCAR 19, and the word itself.
* How it was checked: Lines opened. On new forms that a second reviewer opened with made-up patients the words are there in original CARLOS (d09ece3da), in all three forms, and in OSCAR 19 (Stable 2026 build 5040) in none. The page 2 of 2007 was read, not run.
* New behaviour: package commit ce011f3 for the antenatal records 2003, 2007 and 2012, both birth summaries, the newborn record before 2008 and the chart checklist. We ran its test `view-page.test.js` in Node, 7 of 7 passed. Health passport and immunizations and allergies: read in the packages.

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
* “sympotomatology” beside the total: OSCAR 19 609, OSCAR Pro 610, original CARLOS 636. Lines opened.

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

### COR-188 · Vascular tracker: names of measurements

* `VTForm.xml`, the same file in all three programs: 157–158, 185, 209, 259–260, 310, 319–320 and 528–529.
* Source: Dictionary spelling.
* How it was checked: Lines opened. A second reviewer compared the names of all 53 measurements of the new form with this file by script. The limits, the checks and the stored words are equal.
* New form: package commit fb51467 has a test that lists the eight texts that differ from `VTForm.xml` and allows no other. Run by us in Node, passed. Not in a published form package yet.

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
* Seen by a second reviewer in the browser, both programs, and on paper (page 3): original CARLOS (1f6b9fb1c55) asks “as a result of your physical health?”, OSCAR 19 “as a result of any emotional problems (such as feeling depressed or anxious)?”.
* Visits whose words nobody knows: the packages of `2minwalk`, `home-fast`, `risk-assessment` and `sf36` show them with neutral words and a notice. Until package commit ce4d724 this was so only when the origin of the visit is not known. Now it is so too when the first version of the program for the new forms saved the visit with a package that is not registered in this database. No release of CARLOS had that version. The commit is not published yet. By its author's report such visits of seven forms were opened, changed and kept in the real tables of Ontario (`2minwalk`, `caregiver-sf36`, `fdi-function`, `home-fast`, `risk-assessment`, `sf36`, `rourke-2000`); BC was not run. Test in `old-visits.test.js`: “has neutral words for a visit whose words nobody knows: one of unknown origin, and one that the first engine saved under a release that is not registered (G39, G66)”. We read the change and the test; for the run see COR-105.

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
* “Quetionnaire” in the heading: caregiver, OSCAR 19 `formSF36caregiver.jsp` 231, OSCAR Pro 232, original CARLOS 238; patient, OSCAR 19 and OSCAR Pro `formSF36.jsp` 233.
* How it was checked: Lines opened. No points or totals change.
* “If you unsure”: caregiver, OSCAR 19 256, OSCAR Pro 257, original CARLOS 265; patient, OSCAR 19 and OSCAR Pro 258. The patient page of original CARLOS has it right (`oscarResources_en.properties` 12955).
* “If you are unsure” in the caregiver form: package commit 1befdec, for every visit. We read the change and its test; we did not run it.

### COR-211 · SF-36 for patients: a lost word and words that stand twice

* Introduction: OSCAR 19 `formSF36.jsp` 253, OSCAR Pro 253, “how you feel and how well you are able to do your usual activities”. Original CARLOS takes the text from `oscarResources_en.properties` 12954, and there “well” is missing. In the caregiver form a name from the page's design stood in the place of this word, see A09 in the differences register.
* Question 3a and 3b: original CARLOS has the examples in the text itself (`oscarResources_en.properties` 12988 and 12989) and once more on the page (`formSF36.jsp` 382 and 404). It is the same in French, Spanish, Polish and Portuguese, where the second time is in English. OSCAR 19 has them once (382 and 400).
* Heading: original CARLOS 240 and 244 with the texts 12952 and 12953; OSCAR 19 234 and 237.
* Source: OSCAR 19 and OSCAR Pro, and the caregiver form of the same questionnaire.
* How it was checked: a second reviewer opened every page of the form in OSCAR 19 (Stable 2026 build 5040) and in original CARLOS (1f6b9fb1c55, BC) and saw it. We opened the lines, and in the new form we read the words and the rule for them: package commit 2c30775. No points change.
* The heading: package commit 1befdec. The first line says “Appendix K: Health Status Questionnaire (SF36)”, and “Health and Daily Activities” stands once on each of the six pages, in all five languages and also for older visits. The name of the form in the lists keeps it. We read the change and its test; we did not run it.
* Original page of CARLOS: not corrected. The owner has been asked (23 December 2026).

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

### COR-210 · Laboratory requisitions and intake information, spelling

* “elibility”: `formlabreq07.jsp` OSCAR 19 1057, OSCAR Pro 1063, original CARLOS 1147; `formlabreq10.jsp` 1172, 1359 and 1252. The box for vitamin D of the 2010 edition has the word right, original CARLOS 1268.
* “anitbody”: `formlabreq.jsp` OSCAR 19 729, OSCAR Pro 731, original CARLOS 748; the page for the print, `formlabreqprint.jsp`, has it too (485, 481 and 502).
* “activites”: `formintakeinfo.jsp` OSCAR 19 606, OSCAR Pro 607, original CARLOS `oscarResources_en.properties` 13180. The other languages of CARLOS have the word right. Corrected in package commit a0a7f55; the tests of the form passed when we ran them in Node (18), among them one for this word.
* Source: The word itself.
* How it was checked: Lines opened, and the words read in the packages.

### COR-129 · Medication history (`bpmh`), spelling

* `oscarResources_en.properties` 8397 and 8395 in OSCAR 19, 8956 and 8954 in OSCAR Pro, 11220 and 11218 in original CARLOS.
* Source: The paper of the form has both headings right.
* Languages: the French, Spanish, Polish and Portuguese headings are right and stay.
* How it was checked: Lines opened; text of the paper read.

### Faults of the pull request itself

* Ticks of the study forms: the layouts have a print rule that takes away the tick which the browser draws (`appearance: none`), and nothing draws another one. The engine draws a tick only in boxes that are locked. We counted the rule by a script: 20 layouts of these 16 forms, because four of them have a second layout for old visits. The same rule was tried in Chromium on a small page: on paper the ticked and the empty box looked the same, and the locked one had its tick. We looked at the picture. The forms themselves were not printed. Corrected with engine commit 58d22fcaa8d, in this pull request; not printed by us.
* BC antenatal record 2020: the new form left a question empty when its only rule was “take it from the chart each time”. The author of the correction describes this in commit 16a4a55b9, and says there that it was not run yet. For a time the pull request had 027282862 and not 16a4a55b9; now it has both. We looked this up in its history.
* Medication history: since 85dc5e1f3b2 the texts of a medicine are in a class that `BpmhDrug` extends, and the print of the original page asked only for what `BpmhDrug` declares itself, `PDFController.java` 780 (`getDeclaredMethods`). Lines opened in 981eea7fe. 24 tests of the original print found it. With bbd32bb4ee9 all 758 tests of this form passed, by the report of its author.
* Print that is refused: `JasperTextGuard` came with the new forms and stops the print instead of leaving a text out. Lines opened in 981eea7fe (`BcarPdf.java` 101, `Rourke2020PdfReport.java` 188). “C-section” is named in the message of commit dec56a86f; we did not run it in this state.
* Study number: it stands beside the buttons, and the engine does not print this row. In OSCAR 19 `formfalls.jsp` 226 it is part of the page. Read, not printed. Corrected with engine commit 440596ab0b7, in this pull request. The package test for the study numbers of 18 forms passed when we ran it in Node; the paper was not printed by us.
* Unit of a reading: the published packages of `bc-ar-2020`, `rourke-2017` and `rourke-2020` give the type of the measurement and no unit (`behaviour.json`, `newMeasurement`; we read all three). The engine then took the only measurement of this type that the clinic has and used its words, `MeasurementRules.type` in the state 1330d5e488c. With two that differ it says “The clinic has more than one measurement WT. Nothing was saved.” The vascular tracker adds a second one for height, weight and heart rate, for example “in kg (nnn.n) Range:0-300 Interval:3mo.” (`VTForm.xml` 35). Read, not run.
* Health number of `bc-ar-2020`: the server fills the box and stores what it holds, `FrmBCAR2020Record.java` OSCAR 19 82 and 130, OSCAR Pro 93, original CARLOS 92 and 142; the column has 255 characters. `maxlength="10"` on the box (`formBCAR2020pg1.jsp` OSCAR 19 634, OSCAR Pro 584, original CARLOS 742) cuts nothing that the server puts there. The published packages have `maxLength` 10 (`form.json`, read), and the engine leaves out a number that does not fit (`spec/runtime.md`, message `notice.chartLeftOut`). Package commit fa093a1 allows 255; we read it. By its author's report the 39 tests of this form passed (state a64546f of the packages).
* Who saved a page: the published package has a place for the number of each page (`savedBy1` to `savedBy6`, `form.json`), and nothing fills it (`behaviour.json`). The original has it as a hidden box on every page, `formBCAR2020pg1.jsp` OSCAR 19 183, original CARLOS 201. Package commit 63fce58 writes the number of whoever is signed in for a page when an answer of this page changes, and for page 1 also when the record begins. It has a test, also with two people after each other. We ran the tests of the form in Node, 35 of 35 passed.
* Capital letters of a type: `MeasurementRead.java` in the state 1330d5e488c, 57, compares the letters again after the database has found the reading. The column `type` of `measurements` does not tell them apart (`utf8mb3_general_ci`; looked up in OSCAR 19 for BC and Ontario). The original asks the database only, for example `MeasurementDao.findByType`, OSCAR 19 633–644. The author of 9b74cf5fc41 tried four spellings on MariaDB; read, not run by us.
* Weight for length: the original compares the full time of both readings, `FrmRourke2017Record.java` OSCAR 19 332, original CARLOS 331. The published packages compare the day (`reports.json`, read). Package commit dfe14be has a test for it. In our copy of the packages it could not run, because they were not built again after the change.

## Open questions

**Q-05.** OSCAR 19 `WorkFlowInfo.java` 135 and `WorkFlowList.jsp` 159 call `calculateGestationAge`, which is one too high. The rules file `Rh_workflow.drl` tests <24, ≥24, ≥27, ≤28, >28 and >42.

**Q-06.** Lines opened in OSCAR 19 `formbchppg1.jsp` 111–113 (only `Pneu-C`) and 1090 (row “Pneumo vacc”).

**Q-07.** Lines opened in OSCAR 19: the caption of Form 14 (395) says “Date (day / month / year)”, Form 42 (373, 621) “(day/month/year)”; Form 1 has no such words.

**Q-08.** Page 1 of the paper and its print map were compared for COR-51. Lines opened in OSCAR 19 `formbcar2012pg1.jsp` 2454: the screen names only “Maternity pathway”.

**Q-09.** Lines opened in OSCAR 19 `formperimenopausal.jsp` 1052–1053, original CARLOS 1088–1089, OSCAR Pro 1053–1054. Source opened: [PMC3547645](https://pmc.ncbi.nlm.nih.gov/articles/PMC3547645) (2013): “Menopausal HT is not suitable for long-term prevention of CHD given risks of stroke, venous thromboembolism, and breast cancer”.

**Q-10.** Lines opened in OSCAR 19 `formbcinr.jsp` 450–462 (three targets), 500–503 (heading “Dosage Adjustments for Warfarin Maintenance Target INR 2.0-3.0”), 505–546 (rows, link `…/protoguides/gps/overanticoag.pdf`, note); OSCAR Pro 452–542, original CARLOS 462–560 with `oscarResources_en.properties` 3676–3692. The link did not answer on 22 December 2026 (503). Source opened: [BC Guidelines, Warfarin, effective 18 January 2023](https://www2.gov.bc.ca/assets/gov/health/practitioner-pro/bc-guidelines/doctorsbc-warfarin-guideline_v5.pdf), Table 3: “1.5 < INR < therapeutic range: No change in dose. If two consecutive INRs are low, increase weekly dose by 10-20%”. The rows below 1.5 and above the range are close to the form's. In CARLOS the link is shown only when the clinic has set its address.

**Q-11.** Lines opened in OSCAR 19 `FrmBCINRRecord.java` 118 (`observation_result_status='F'`), original CARLOS 228, the earlier native `NativeInrLabs.java` 121. Source opened: [HL7 table 0085](https://terminology.hl7.org/6.1.0/CodeSystem-v2-0085.html), code C: “Record coming over is a correction and thus replaces a final result”. New sheet: package commits 89ae5ef and 72dfd44; they need the status of each result, which the program in this pull request gives now. We ran the 26 tests of `bc-inr.test.js` in Node, all passed, and a case of our own: 3.4 (final) and 4.3 (corrected) of one day. Results that are not final yet, and those that the laboratory marked as deleted or wrong (codes D and W), are left out without a word.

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

**Q-23.** Lines opened in OSCAR 19: `BpmhFormHandler.java` 466 calls `findByDemographicId(…, false)`, which looks only at “archived”; OSCAR Pro 391 and CARLOS `BpmhForm2Handler.java` 569 the same. Imported medicines: an import can store that the state is not known, `CdsClinicalNormalizationService.java` 87–90 and 827 and `Drug.setCdsCurrentness` in CARLOS. The program in this pull request passes this on now, but the list does not show it.

**Q-24.** Lines opened in OSCAR 19 `formbcbirthsummo2008.jsp` 932–936; print map `bclb2008PrintCfgPg1.txt` 91–94.

**Q-25.** See COR-85.

**Q-26.** Lines opened in OSCAR 19 `FrmBCAR2012Record.java` 90 and 107. `NativeAntenatalWorkflow.java` 210 holds the message. Moved from “clear”: the original does this on purpose, and both ways are reasonable. The button of the originals: `syncDemo`, OSCAR 19 `formbcar2007pg1.jsp` 200, `formbcar2012pg1.jsp` 163. Read in the package: the button stands on all three pages. Rourke, in the record class of each edition (`FrmRourke2006Record.java` and the others): OSCAR 19 2006 77–87, 2009 102–122, 2017 108–134; original CARLOS 2006 84–94, 2009 107–127, 2017 113–139, 2020 100–126; OSCAR Pro the same. The message “Synchronizing demographic information” is an alert everywhere, but in Rourke 2009 of OSCAR 19 it goes only to the log of the browser (`formrourke2009complete.jsp` 738). New forms: read in the packages (`chartRefresh`), not run.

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

**Q-59.** Lines opened: without an open pregnancy the save always adds one, OSCAR 19 `FrmFormRHPreventionAction.java` 134 and 147–153, original CARLOS `FrmFormRHPreventionController.java` 163–181, OSCAR Pro 134 and 152. Original CARLOS refuses the save when the form was opened by a link that names a closed pregnancy (175–177). Not run.

**Q-60.** Lines opened in OSCAR 19 `formbcinr.jsp` 33 and 562–597 and `FrmBCINRRecord.java` 73–102, and in original CARLOS `FrmBCINRRecord.java` 161 ff. Without a saved sheet, `getLastLabDate` takes the last date of the patient’s latest sheet. The page places results only when the sheet is saved (`formId!=0`), and then it looks at this sheet alone. A sheet without a date starts at 20/04/2002. In the new form a second reviewer ran the case outside of a server with 21 and with 23 results: the new sheet had the oldest 20. The way round with the last row was run too.

**Q-61.** The chart goes through the table `encounterForm` and looks for saved records of each form in it, OSCAR 19 `EctDisplayFormAction.java` 96–135. The table is filled in original CARLOS by `V1.0.2__on_data.sql` 17205 and `V1.0.2__bc_data.sql` 22671. None of the six is in either of them, nor in the scripts of OSCAR 19 and OSCAR Pro (searched again in all of them, also in `caisi/initcaisidata.sql` and in `release/patch19.sql` of OSCAR 19). The Rh form is linked in `addRhInjection.jsp` 56 (OSCAR 19), and original CARLOS opens it in `RHWorkFlow.java` 163. A search of all pages and scripts of OSCAR 19 and original CARLOS found no link to the other five. The report of the rehabilitation study offers the satisfaction and the internet form for a report between two dates, `oscarReportRehabStudy.jsp` 68–69, but it does not open a record. The invoice shows an empty page to anybody but the person who saved it, `formInvoice.jsp` 47. The database scripts of the three programs do not create its table, so a saved invoice can exist only where a clinic has added it. Not run.

**Q-62.** See COR-101.

**Q-63.** See COR-134. Each save makes a new row, and the versions of one record have the same patient and the same `formCreated`. A 0 in the very first version can only come from a person, because the program stores nothing for an open question there. A 0 after a version without an answer comes from the program if page 1 or 3 was saved, and from the program or from a person if page 2 was saved. The score and the date of the scale on the sheet (`ar2_labEdinScore`, `ar2_labEdinDate`, on pages 2 and 3) are typed by hand and speak for a scale that was done, and so do the follow-up ticks beside them. The notice for clinics is `review/edinburgh-scale-zeros.md`.

**Q-71.** See COR-166 and COR-171. Each save adds a row to `formRourke2017`, and nothing deletes or changes an older one: the run above left the first version as it was. The new form was not looked at for this question.

**Q-64.** What the forms write besides their own record, and what each program asks for. “Forms” is `_form`, “w” means the right to write, “r” to read. Every new form also needs the right to read the patient. Lines opened; nothing was run with other roles. The WorkSafeBC report stands in the table only for comparison. It is no question: its original asked for the right to billing alone, and the new form does the same from package commit e43b354 on, not published yet, with engine commit 9597cb0d6ba, which is in this pull request now. We read the commit; its browser tests were not run by us.

| Form | What it writes or needs | New form asks for | OSCAR 19 asked for | Original CARLOS asked for | Delivered roles that could do it before and are refused now |
| --- | --- | --- | --- | --- | --- |
| WorkSafeBC report | The report, for the claim | Billing w to save, billing r to open, and patient r, with the next form package. Until then forms w, billing w, patient r | Billing w (`formwcb.jsp` 31) | Billing w (`WcbFormController.java` 96), billing r to open (`ViewWCBController.java` 76) | **Locum, psychiatrist, receptionist**, until the next form package |
| Vascular tracker, “Save and Exit” | Measurements, also the ticks for the diagnoses | Forms w, measurements w; billing r for the line about the flu shot, which neither original asked for | Forms w (`FrmFormAction.java` 97) | Forms w (`FrmFormController.java` 165) and patient w (168) | None |
| Rh immune globulin | An injection in the preventions; the pregnancy on the work list | Forms w; preventions w for an injection | Forms w (`FrmFormRHPreventionAction.java` 105, `FrmFormAddRHWorkFlowAction.java` 57) | Forms w (`RhFormRequestGuard.java` 29) | None |
| BC antenatal record 2020, Rourke 2017 and 2020: window for a measurement | One measurement, when somebody asks for it | Forms w, measurements w | Patient w (`MeasurementDataAction.java` 228) | Patient w and measurements w (`MeasurementDataController.java` 560–565) | None: the forms themselves need forms w |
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
* Not decided: the owner wants it looked at separately (23 December 2026, by the coordinator's report), issue 7475. **This pull request does not correct it.** A draft for the chart, the pages of preventions, the reports, and the messages to the vaccination registry (DHIR) and to other systems (FHIR) was made and taken out again (349dd306263 and da69dbad442). It can be the starting point there. It did not cover the dashboards.
* For that work: the import writes an empty text, and the program reads that as a blank. We ran the class of Hibernate 7.4.14 alone that does this, with its rules for MySQL: an empty text gives a blank, and NULL gives nothing. So both must count as “no status”. The import keeps the empty text until the next version of `carlos-ctl`, engine commit 75f5ed09d6c.
* An entry with NULL in `refused` or `never`: the pages of the release (32c5f4f151a) cannot load it (`char`, `Prevention.java` 103 and 104). An empty text or a blank can be loaded and counts as given. Both were run with the classes of the release, on MariaDB 11.8 with made-up rows; we read the result file. By the source the page then says that preventions could not be read.
* **This pull request does not change that.** `Prevention.java` and `PreventionListItemDTO.java` are exactly those of the release again, since commit 1e7747a694c (compared with 32c5f4f151a). The new forms read the table themselves (`StoredPreventionDao.java`, `PreventionListOperation.java`) and give the state “unknown” for all three: NULL, an empty text and a blank. One such entry no longer hides the others, and it can be taken out in the Rh form. We read the lines and their test (`PreventionStatesIntegrationTest`); we did not run it.
* **The mark for “deleted” is not read in this way yet.** The new forms ask for `deleted = '0'` (`StoredPreventionDao.java` 64, state 829f56b8360), so an entry with an empty text or NULL there is left out, and nothing says so. The list beside the original Rh form shows an entry with an empty text: everything that is not marked “1” counts as not deleted (`PreventionData.java`, original CARLOS 309 and 675, OSCAR 19 222 and 590). An independent review found this and a second reader confirmed it; we read the lines. To count such entries: `SELECT COUNT(*) FROM preventions WHERE deleted IS NULL OR deleted NOT IN ('0','1')`.
* Other places that show such an entry as given, by the source: the print of the chart (`CaseManagementPrintPdf.java` 331), the list of preventions in the rich text letter (`RtlPreventionsController.java` 150), the list of injections beside the original Rh form (`RhInjectionDisplay.jsp` 102) and the SOAP list, which has only “refused: yes or no” (`PreventionTransfer.java`).

**Q-72.** `formInvoice.c_phn` is `varchar(20)`, `V1.0.59.102__preserve_optional_invoice_history.sql` 36. The files for the database in OSCAR 19 and in the reference state of original CARLOS do not have this table. So an OSCAR 19 database has it only where a clinic made it. The page puts the number, the version and the type in brackets into the box, `FrmInvoiceRecord.java` 43 in OSCAR 19 and in original CARLOS. In the chart the number alone can have 20 characters (`demographic.hin`, `V1__baseline_schema.sql` 2435 and 2504).
* The import: `carlos-ctl` 1.5.5, `o19forms.py` 59–66 and 113, compares the type of each column and stops with “incompatible native form column types or nullability”. The state of 1.6.0 that we have does the same.
* The other forms: the migration `V1.0.59.108` widens 13 columns of `formLabReq`, `formLabReq07`, `formLabReq10`, `formConsult` and `formCounseling` (eight of them to 40 characters). `formInvoice` was taken out of it with engine commit 65ac3400879. `database/mysql/migration/README.md` has the reason.
* The new form: the package takes 40 characters (`form.json`), and the save of a text that is longer than its column is refused (“… is too long to be saved”). If the package takes only 20, a longer health number is left out with a notice (`docs/native-forms/spec/runtime.md` 123). Read, not run.

**Q-73.** The window that saves the reading has an empty text for the position: `demographicMeasurementModal.jsp`, original CARLOS 124, OSCAR 19 48, OSCAR Pro 23. The save takes what the window sends and does not look at the list of the clinic, `MeasurementDataController.java` 358 in original CARLOS. The blood pressures that come with the program: original CARLOS `V1.0.2__on_data.sql` 34997, only “sitting position”; OSCAR 19 `oscardata.sql` 1439, four of them. The new form names no position (`bc-ar-2020`, `behaviour.json`). The engine took the only one that the clinic has, as its author reports. With engine commit 164a19b138b, in this pull request now, the form has to name it, so an answer is needed. A clinic whose data came from OSCAR 19 can have more than one. Read, not run.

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

**Q-75.** Lines opened in OSCAR 19: `formwcb.jsp` 54–57 sets a mark “readonly” that nothing uses, and the buttons to save (760–764) are always there; `WCBAction2.java` 76–86 stores a new row at each save. Original CARLOS: `WcbFormController.java` 102–112 answers “This WCB form is already saved.”, and `formwcb.jsp` 821 leaves the buttons out. New form: read in the package. Not run for this question. In a run of OSCAR 19 by a second reviewer each version of one report had its own time of creation (15:15:45, 15:16:02 and 15:16:11), and the list of reports shows this time as the date (`wcbForms.jsp` 84). The new form sets it once, with the first save (`storage.json`).

**Q-76.** Lines opened. The function that closes the boxes (`disableEyeExam`) looks first for a box `iExValue`, which the page does not have, so the script stops before it reaches the HbA1c and the counselling: `formVTForm.jsp`, OSCAR 19 511–512, 525–543, OSCAR Pro 512 and 526. The section with the eye findings is folded in, and a click on its heading opens it. Original CARLOS repaired the function (585–625). New form: read in the package. A result is checked against its limits only when it is filed in the chart, and the closed boxes stay closed as in CARLOS (package commit 32b5117; its tests run by us in Node, passed). Not run in OSCAR 19.

**Q-77.** The words are in `labReqForm2010.pdf`, at the upper edge in the middle. The file is the same in OSCAR 19, OSCAR Pro, original CARLOS and the new form (compared byte for byte). The text of all 87 PDF files of original CARLOS and of the sheets of the new forms was searched for the names of the programs and for “printed from”: only this file has them. Sheets that are pictures have no text to search. Of these we looked at the head and the foot, and at the pictures inside the other sheets: no name of a program. The counselling note and the medication history name an institution; that is Q-51. The lists that the print program writes from were searched too, without a result. The third line that OSCAR 19 adds at the foot of a PDF (“Created by …”) is another thing, see COR-94.

**Q-79.** Answered: see COR-205.

**Q-80.** Answered: see COR-38.

**Q-81.** The mark: OSCAR 19 `CMLHandler.java` 659–668 and `GDMLHandler.java` 919–929 (“BLOCKED” in field OBX-13); original CARLOS 748 and 1057, and also `MDSHandler.java` 1277 ff. (“Y” in field ZPD-3). Shown on the page of the report: `labDisplay.jsp` OSCAR 19 2118, original CARLOS 2649. OSCAR Pro reads one mark for the whole report and shows it above the results (`labDisplay.jsp` 1437–1441). Stored with the measurement under the name `blocked`: OSCAR 19 `Hl7textResultsData.java` 135 and 272–277, original CARLOS 386 and 475; OSCAR Pro does not store it. The page of the measurements writes only the number: `DisplayHistory.jsp` OSCAR 19 226, OSCAR Pro 163, original CARLOS 223. We searched OSCAR 19 and original CARLOS for the stored mark, and no page reads it. Other pages of the chart with measurements were not looked at one by one. In the engine the operation `lab.results@1` gives no value for a measurement with this mark, but no form of the 61 uses it for measurements: the INR record asks for the reports in their own tables. These have a column for the same field (`hl7_obx.user_defined_access_checks`), and neither the original INR record nor the new form reads it. Lines opened, not run.

**Q-82.** MDS: `MDSHandler.java` turns D, X and W into “DNS”, and the filing leaves “DNS” out, see COR-199 for the lines. When the program finds that the two reports belong together (the same accession number), it takes the values of the version before out of the measurements first, so then nothing wrong stays (OSCAR 19 `Hl7textResultsData.java` 91–107, original CARLOS 126–148). Time: `getTimeStamp` takes the field OBR-22, “results report/status change”, and the time of the test (OBR-7) only when OBR-22 is empty: `BioTestHandler.java` OSCAR 19 188–198, OSCAR Pro 214–224, original CARLOS 199–209; `TRUENORTHHandler.java` OSCAR 19 146, OSCAR Pro 172, original CARLOS 155–167. `GDMLHandler.java` did the same in OSCAR 19 (141) and OSCAR Pro (161). Original CARLOS has changed it: the time of the test comes first, and a note in the source calls OBR-22 a time that “can change when the lab sends a correction” (207–212 and 276–287). Lines opened, not run.

**Faults of the pull request, forms of one province.** OSCAR 19 `EctDisplayFormAction.java` and original CARLOS `EctDisplayFormController.java` 182 offer every row of the list that is not hidden, that is, whose order is not 0; neither looks at the province. The new code looked at the province first. Lines opened, not run. The author of `54ce8a63ec0` added tests for both provinces; we did not run them.

**Q-83.** The calculation is `UtilDateUtilities.calcDate` (state 2598aadb9fa, 107–115). It makes a date of the three texts of the chart without a check, see COR-147. We searched the classes of the original forms for it, and then their pages and print files for the value.

A second reviewer then ran 57 forms in original CARLOS for BC (1f6b9fb1c55, 23 December 2026) with 1980/00/21 in the chart. Each was opened, and saved once where it can be. We read the result file and compared it with the source:

* **19 forms stored 21 December 1979.** Four of them do not do so any more with this pull request: the BC antenatal record 2020, intake information, risk assessment and the oldest laboratory requisition. The other 15 are marked with * in the table.
* **Four forms stored an age**, “47 years”: those in the second row of the table.
* **Three forms have the date without a place in the record:** both growth charts (a hidden box, for the ages and the paper) and the medication history (on the page, and by the source on the paper).
* Mental health Form 42 has only the year 1979 in a hidden box. No page and no paper shows it.
* The invoice and the discharge summary were not in this run.

The same reviewer ran it again with the original pages as this pull request has them (3540b99ee51, the same day): 58 forms in BC, now with the invoice, and 48 in Ontario. We read both result files.

* **16 forms stored 21 December 1979 in BC:** the 15 with * and the invoice (`formInvoice.dateOfBirth`; a new database has this table only since migration `V1.0.59.102` of this pull request). In Ontario it was the same for the 11 of them that Ontario has.
* The same four stored “47 years” in both provinces.
* The BC antenatal record 2020, intake information, risk assessment and the laboratory requisitions stored no such date (all three editions in Ontario, the oldest one in BC).
* The discharge summary has no new form and was not run. It was read.

What goes to WorkSafeBC: the claim takes the date of birth from the bill, `WCBTeleplanSubmission.java`, original CARLOS 314, 317 in this pull request. The bill has the parts as they stand in the chart (`DemographicData.getDob`, 253, `BillingCreateBillingController.java` 133). The page for correcting a claim makes the date from the chart at each save and stores it in the report (`TeleplanCorrectionWcbController.java`, original CARLOS 305). In the run the report had 1979-12-21 before and after that save.

Not a form, but the same fault: the page for quick billing in BC makes the date of birth of its MSP claims in this way too (`QuickBillingBCHandler.java`, original CARLOS 300, OSCAR 19 306), and writes it into the bill (471, 551 and 566; OSCAR 19 487, 567 and 582). This was read, not run. Nothing is changed there; the owner has been asked.

| What the clinician sees | Record class |
| --- | --- |
| the date of birth (20) | `FrmBCARRecord` * (through `FrmRecord.setDemoProperties`, 112), `FrmBCAR2007Record` *, `FrmBCAR2012Record` * (63, through `Demographic.getBirthDay`, 1728, which calculates in the same way), `FrmConsultantRecord` *, `FrmDischargeSummaryRecord`, `FrmGrowthChartRecord`, `Growth0To36FormService`, `FrmInvoiceRecord` *, `FrmMentalHealthRecord` * (referral, assessment and outcome), `FrmMentalHealthForm14Record` *, `FrmRhImmuneGlobulinRecord` *, `FrmRourkeRecord` *, `FrmRourke2006Record` *, `FrmRourke2009Record` *, `FrmRourke2017Record` * and `FrmRourke2020Record` * (both through `RourkeLegacyDisplay`), `FrmchfRecord` *. Three that take the date in another way, seen only in the run: the counselling note * (`formCounseling.jsp` 203) and the medication history (`formBPMH.jsp` 271, `PDFController.java` 603), both with `Demographic.getFormattedDob`, 1564; the WorkSafeBC report * (`ViewWCBController.java` 137 puts the parts into the box, `WcbFormController.java` 775 makes a date of them) |
| only an age (4) | `FrmAnnualRecord`, `FrmAnnualV2Record`, `FrmMMSERecord`, `FrmPeriMenopausalRecord` |
| nothing: the class makes the date or the age, but no page and no print file has a place for it (12) | `FrmBCBrithSumMoRecord`, `FrmBCBirthSumMo2008Record`, `FrmBCNewBornRecord`, `FrmBCNewBorn2008Record`, `FrmAdfV2Record`, `FrmBCClientChartChecklistRecord`, `FrmBCINRRecord`, `FrmMentalHealthForm1Record`, `FrmMentalHealthForm42Record`, `FrmPositionHazardRecord`, `FrmCounsellorAssessmentRecord`, `FrmReceptionAssessmentRecord` |
| no other date any more | `FrmLabReqRecord`, `FrmLabReq07Record`, `FrmLabReq10Record` (COR-209), the 16 study forms (`RehabSnapshot.birthDate`); `FrmBCAR2020Record` shows the parts as the chart has them |

* The ages in the rest of CARLOS come from `Demographic.getAge` and `Utility.calcDate`, which calculate in the same way (`Demographic.java` 1474, `Utility.java` 691). `Demographic` puts a fixed value in the place of an empty part, not of 00.
* To count such charts: `SELECT COUNT(*) FROM demographic WHERE month_of_birth NOT BETWEEN 1 AND 12 OR date_of_birth NOT BETWEEN 1 AND 31`. It counts empty texts too, but not a part without any value (NULL) and not a day such as 31 February. We tried it in MariaDB.

**Q-49.** Lines opened in OSCAR 19 `ViewWCBAction.java` 106–107, original CARLOS `ViewWCBController.java` 116–117. `WcbProjection.java` 140.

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
* Chart checklist, position hazard, self-assessment, intake information and internet access: only text and field names were read, apart from the runs named at COR-200 and COR-202.
* French text, fax output and long continuation pages of the medication history.
* Forms outside the 61. One mistake was seen by chance. In the Ontario antenatal record 2017 of OSCAR 19, pages 3 and 4 have the first and the last name crossed: the box “Last Name” shows the last name and saves it as the first name, and the other way round (`formAR2017Record3.jsp` 683 and 686, `formAR2017Record4.jsp` 677 and 680). OSCAR Pro has it on page 4 (225 and 228), and its page 3 shows the first name under “Last Name” (234). Original CARLOS has no such page. Lines opened. It matters when such records are imported.
