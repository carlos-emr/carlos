<!-- Copyright (c) 2026 CARLOS Contributors. All Rights Reserved. SPDX-License-Identifier: AGPL-3.0-only -->

# Notice for clinics: Rourke 2017 in CARLOS, stored ticks that disappear

**When you open a saved Rourke 2017 record, the page does not show the stored ticks. It shows “Not Discussed” at every
question. The next save writes that into the record.** There is no message. The page also saves by itself: one typed word is
enough. A printed record has no ticks at all.

**Every pre-release from 2026.08.0-alpha1 to 2026.08.0-beta10 has this fault. 2026.08.0-beta11, published on 22 December 2026, has
the correction. If you use beta10 or an older version, please update to beta11.** The update does not repair visits that were
already saved again. For these visits this page tells you how to find them and where the right answers are.

This page is for every clinic that uses or has used the Rourke 2017 form in one of the versions with the fault. Records
that came from OSCAR 19 are concerned too, as soon as somebody opened them in such a version. You do not need the new forms for it. It is
about finding the records. It is not a clinical guideline.

## What happens

The answers were stored correctly at the first save. When the record is opened again, the page reads the typed texts, dates and
measurements, but not the ticks. Then it sets “Not Discussed” wherever it sees no answer. Each save makes a new version of the
record with what the page shows.

Run in the original forms of CARLOS (state `d09ece3da`), in British Columbia, with a made-up patient:

| What was done | What was stored |
| --- | --- |
| New record with 233 answers other than “Not Discussed”, saved | All 233 answers |
| The record was opened | The page showed none of the 233, and “Not Discussed” at all 434 questions that have this choice |
| The open record was printed | The paper had no tick on any of its four pages |
| The record was left open for 35 seconds without a change, then closed | Nothing new |
| Opened, nothing changed, “Save” or “Save and Exit” | A new version without the 233 answers |
| Opened, one word typed into a text box, no button pressed | The same, by the automatic save within 30 seconds |
| The first version was opened again from the list of saved versions | It still holds the 233 answers in the database, but the page does not show them |

| Program | What we know |
| --- | --- |
| CARLOS, published pre-releases 2026.08.0-alpha1 to beta10 | **They have the fault.** The same code, read in each of them |
| CARLOS, published pre-release 2026.08.0-beta11 of 22 December 2026 | **It has the correction** (#7368), read |
| CARLOS, `main` since 19 December and `release/2026.08` since 22 December 2026 | Corrected (#7368, #7462), read |
| OSCAR 19 (Stable 2026 build 5040) | Not concerned. Run with the same steps: all 233 answers were shown and printed, and a save kept them |
| OSCAR Pro | Not concerned, read only |
| Rourke 2020 in CARLOS, state `d09ece3da` | Not concerned. Run in the same way: all 225 answers were kept at every step |

## Until you have updated to 2026.08.0-beta11

* **Do not save an old Rourke 2017 visit again**, and do not type or tick anything in its form. Every key and every ticked box
  counts as a change, and the page then saves by itself. If you open the visit only to look at it and close it again,
  nothing is stored.
* Do not read “Not Discussed” on the page as an answer, and do not rely on a paper without ticks. The person who
  looks after your server can read the stored answers of a visit with the last part of the query below.
* Ask the person who looks after your server for the update. Beta11 shows the stored ticks again.

## What the update does not do

* **It does not repair a visit that was already saved again without its ticks.** The newest version of such a visit still says “Not
  Discussed”, and beta11 shows that as if somebody had chosen it. Paper that was printed from it, or from any visit before the update,
  stays without the ticks.
* The right answers are not lost: an older version of the visit still holds them. How to find these visits, and what to do with them, is
  below.
* From alpha19 to beta11, the printed Ontario laboratory requisition 2010 lacks the last digit of the year, month and day of birth
  ([COR-203](../corrections-for-review.md)). From beta2 to beta11, large boxes on three printed BC forms and the position hazard form have only their first
  line ([COR-171](../corrections-for-review.md)).

## How to find the records

Ask the person who looks after your server to run [rourke-2017-lost-ticks.sql](rourke-2017-lost-ticks.sql). It only reads. How
to run it stands at its head. **The result lists patients: handle it like a chart.** It has two lists, and a last part that
shows the answers of one version:

1. **One line for each version that still has answers which the next version has lost.** It names the patient, the day on which the
   record was started, the last version with the answers and the versions after it. The line with the most lost answers comes
   first. Look at `lost` and `answers_after`: 233 lost and 0 after is what the fault does. A small number after it means that
   some answers were ticked again, or that new ones were added. `still_missing` says how many of the lost answers are missing
   in the newest version too. No line is left out because its number is small.
2. **The single answers that are still missing**, with the version that holds them. The names are those of the database: page,
   question, age and answer.

**The lists cannot tell the fault from a person.** A “Not Discussed” that somebody chose on purpose looks the same as one that
the page put there. Many lost answers at once are very probably the fault. One or two can be a real change. A person who knows
the visit has to decide. A version that was saved before your clinic began to use CARLOS cannot come from this fault. Two
records of one patient that were started on the same day are compared as if they were one.

**The older version still holds the right answers.** A save of this form does not delete or change an older version. In a
corrected version of CARLOS, beta11 or later, the older version shows its ticks when it is opened from the list of saved versions.

**Please do not repair the records with a script.** A script cannot know which “Not Discussed” is real, and the newer version may
have new answers.

Other places can carry the wrong version on. By the source, the CDS export gives each version as it is stored, so a version
that has lost its ticks is exported without them. We did not run that.

## What to do with them

This is not decided by the project. It is question Q-71 in the [review list](../corrections-for-review.md). The proposal there
is to update to beta11 first, and then to go through list 1 from the top, to look at the last version with the answers and to enter the
lost ones again by hand.

The new form shows what is stored. A “Not Discussed” that came from this fault stays in it until somebody corrects it, and it
has no mark. The number of this entry in the review list is COR-166.
