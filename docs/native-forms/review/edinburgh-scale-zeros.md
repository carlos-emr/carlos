<!-- Copyright (c) 2026 CARLOS Contributors. All Rights Reserved. SPDX-License-Identifier: AGPL-3.0-only -->

# Notice for clinics: Edinburgh depression scale in the BC antenatal records 2007 and 2012

**Question 10, about thoughts of self-harm, can read “Never” although nobody has answered it.** The program stores 0
points for a question that was left open, at the next save of the record. There is no message, and the 0 is printed too.

This page is for every clinic that uses these two forms in OSCAR 19, OSCAR Pro or CARLOS. You do not need the new forms
for it. It is about finding the records. It is not a clinical guideline.

## What happens

* One question was left open: it becomes 0 at the next save. The other answers stay.
* Nobody touched the scale: all ten questions become 0, and the total is 0. The record reads as if the patient had been
  asked and had no complaints.
* The next save can come from any page of the form. On pages 1 and 3 the scale is not shown, so nobody can notice it there.
* The number of drinks in the TWEAK becomes 0 in the same way.

In the record, a 0 that the program stored looks the same as a 0 that the patient gave. Each save keeps the version before,
and that version still shows the question open. In CARLOS we opened both versions from the list of saved versions: the older
one had no answer at question 10, the newer one said “Never”.

| Program | Question 10 left open, page 2 saved twice | Question 10 left open on page 2, then page 1 or 3 saved | Nobody touched the scale, page 1, 2 or 3 saved twice |
| --- | --- | --- | --- |
| OSCAR 19 (Stable 2026 build 5040) | Run in both editions: it became 0, “Never” | Not run, the same code | Run in both editions: ten times 0 |
| CARLOS, original forms | Run in both editions: it became 0, “Never” | Run in both editions: it became 0, “Never” | Run in both editions: ten times 0 |
| OSCAR Pro | Read only, the same code | Read only, the same code | Read only, the same code |

The runs were made with a made-up patient. The database was not set to strict checking. With strict checking, OSCAR 19
stopped with an error page instead: a record with an open question could not be saved a second time. So if your records with
open questions were saved more than once, your database was not set to strict checking, and this notice concerns you.

## How to find the records

Ask the person who looks after your server to run [edinburgh-scale-zeros.sql](edinburgh-scale-zeros.sql). It only reads. How
to run it stands at its head. **The result lists patients: handle it like a chart.** It has three lists, each for the edition
2012 and then for 2007:

1. **All ten answers are 0.** Hint A: the program stored them, and nothing else speaks for a scale that was done. Hint B: the
   ten 0 came after a version without answers. Hint C: there is a sign that somebody did the scale. Hint D: somebody chose
   the ten answers.
2. **A question was left open in a scale with other answers, and the next version has 0 there.** Records with question 10
   come first.
3. **The scale has points, but some questions went from no answer to 0** before or when it was filled in. This list can be
   long, and many of these answers can be real. Records with question 10 come first.

In lists 2 and 3, the column `question_10` says “1: the program stored the 0” when the 0 came with a save of page 1 or 3. “2:
was open, then 0” means that the program or a person did it. “3: not concerned” means that only other questions are
concerned. The lists show what may have happened. Only the patient and the clinician can say what is right.

A record that was saved only once has no 0 of this kind yet. It gets one at the next save in the old program.

## What to do with them

This is not decided by the project. It is question Q-63 in the [review list](../corrections-for-review.md). The proposal
there is to begin with question 10 and with patients who are pregnant or gave birth recently, and to ask again where it is
likely that nobody asked.

As long as you use the old forms of OSCAR 19, OSCAR Pro or a published version of CARLOS, an open question cannot stay open. If a
scale was not done or not finished, write that into the notes of the record.

The old forms of CARLOS are corrected in the program (22 December 2026), but no published version has the correction yet;
2026.08.0-beta11 does not have it. With it, an open question stays open there too. A 0 that is already in a record stays 0.

In the new forms, an open question stays open. An old 0 that the program may have stored will get a mark beside the question.
The mark is built, but it is not in a delivered version yet (COR-134).
