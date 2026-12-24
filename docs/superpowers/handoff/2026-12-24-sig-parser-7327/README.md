# Handover: review and plan for #7327 (reading prescription directions)

State of 24 December 2026. For the session that continues this work. **Delete this folder before anything here is
merged into a release branch**: it is one commit of its own, so it can be left out.

## Where things stand

| | |
| --- | --- |
| Pull request | #7327, `fix/7233-rxutil-review` into `release/2026.08`, open, head `8dcc5dd73f`. Its code was reviewed and **not changed** |
| Verdict | Keep the new parser, do not merge it yet. It is far better than the release on ordinary directions, but it gives new wrong quantities without a notice and saves generic drugs under a brand name |
| This branch | `claude/bold-maxwell-c8xmzb` = answer-key branch `claude/festive-euler-mxlvhz` (`fb826259e9`) + one commit with licence records + this folder |
| Answer key | 8,657 directions with a worked-out answer and 29,705 recorded published texts. It is on this branch and **not on #7327**. No clinician has checked the answers |
| Repairs | None is in the code. `tried-repairs.patch` is a trial that proves the plan, not a finished patch |

This branch lacks the last commit of #7327 (`8dcc5dd73f`) and adds no production code to it. A trial merge of the
answer-key branch into #7327 has no conflict, and the licence commit applies to the result.

## Files

| File | What it is |
| --- | --- |
| `review.md` | All 114 findings with examples, cause and repair; the 163 points of the other reviewers with a verdict; the whole plan; 25 decisions; sources and licences; limits |
| `gate-directions.tsv` | 8,734 directions with the right quantity and what the release, #7327 and the trial repairs give. Column `right`: `N`, `N or M`, `none`, `N or none`, or `not N` (that number is wrong) |
| `tried-repairs.patch` | Applies to `8dcc5dd73f` with `git apply`, not to this branch. 53 files, +1,920 −355. Without repairs for S5, S6, S10, S20, P42 and P58; 98 of 6,680 unit tests of `prescript` change with it |

## Known issues on #7327

8 critical and 40 high findings of 114. A second agent tried to refute these 48 except D9: none fell, 7 held only in part.

**Critical: ordinary wording saves something wrong, and the card does not show it**

| | Problem | Example: #7327 (right) |
| --- | --- | --- |
| S1 | A generic picked from the drug list is saved under DrugRef's example brand. Came with `8dcc5dd73f` | lorazepam is saved as ATIVAN |
| S2 | A written count saves no length, so the drug ends on its first day. Unless it is long-term, it leaves the active list and the interaction check the next day | `1 tab daily #30` |
| P1 | A weekday or a day off becomes the schedule | `Take 1 tab daily x 4 weeks, weekends off` 8 (20) |
| P2 | A change of dose is dropped when its verb is not on a list | `1 tab daily x 28 days, double on Sundays` 28 (32) |
| P3 | `then` with a differently worded step loses the step | `1 tab BID x 7 days then stay on 1 tab daily x 7 days` 14 (21) |
| P4 | A day number is counted as a length | `Take 2 tablets on day 1, then 1 tablet daily on day 2 through day 5` 3 (6) |
| P45 | French `Donner` (give) is read as `dinner` and adds a dose | `Donner 1 co le matin x 90 jours` 180 (90) |
| P46 | A count after a dose in mg is multiplied as the dose | `500 mg BID, 14 caps, 7 days` 196 (14) |

**High, by group**

- *Saved data:* a name typed last makes the next save fail with 409 (S3); cycles and finished steps save no length or a
  wrong one (S7, S8); renewals and favourites change their length (S18, on the release too); some eye prescriptions
  cannot be renewed and block the others (S19).
- *Counting:* averages instead of days (P5, all 135 wrong numbers of 1,576 schedules); written maximum not checked (P6);
  repeated courses counted once (P7, P33); alternating places counted as both (P37).
- *Dose and product:* P8, P9, P11, P12, P13, P32, P35, P48, P52, P64, P65.
- *Words dropped or misread:* P14, P15, P20, P21, P23, P29, P30, P31, P40, P47, P54, P55, P59, P60 (warnings in front of
  the directions), P63.
- *Proof:* the answer type cannot say what was skipped (D2); no test on #7327 notices the seven wrong answers of the
  review of 23 December (D4); the tests are nearly all by the author of the parser (D9); `a84e1b3e57` raised the wrong
  numbers on the published texts from 36 to 54 unseen (D19).

## Measured

| | Release | #7327 | Trial repairs |
| --- | --- | --- | --- |
| 601 everyday directions: right quantity saved, or rightly none | 249 | 529 | 531 |
| The same: wrong quantity | 13 | 4 | 5 |
| 1,576 schedules counted day by day: wrong quantity | 765 | 135 | 0 |
| 1,500 texts with an added sentence, nearly always one that changes the count: a number is still shown | 714 | 274 | 137 |
| 146 errors that were not on the list the trial repaired: wrong quantity | 20 | 127 | 70 |

## Decided by the owner

- The part that reads and calculates directions is replaced **entirely**, with no old code and no bridge left. The rest
  of the prescribing card is touched only where this part needs it.
- This level of development happens on the beta branch `release/2026.08`.
- The published directions (NHS, HL7 FHIR, doseminer, Karystianis, McTaggart, PxCorpus, FDA) stay, are merged **with**
  this work, have correct licence records, and serve as reference and validation.
- Text is copied only from sources whose licence allows it. Other sources are cited, never copied.
- **The plan in `review.md` replaces the five-checkpoint plan** of 23 December on #7327, which is still headed as
  authorized scope there (decision 6, 24 December).
- **The older full-page editor (`WriteScript.jsp`) is removed**, and the prescribing card takes its place: the 11 links on
  six pages open the card (decision 2, 24 December). Lost with it: directions built from fields, the PRN checkbox, the
  suggested range, the phrase list and the box for own instructions.

## Next steps

1. Get decision 1 below: the owner names the people who check the answers.
2. Merge the licence commit of this branch (not this folder) into #7327, before the next change of the parser. The key's
   tests are then **red on purpose**: 253 of 8,657 answers differ (83 in the quantity), and 716 of 29,705 recorded texts.
   Never edit an answer to make them pass.
3. Repair #7327 in the order of step 1 in `review.md`: saved data, parser rules, product and counting, what the card
   says, readers of the saved columns, housekeeping. The conditions for the merge stand there.
4. Step 2: one object on the server for the entered values. Step 3: one page script.

Beside these steps: remove the older full-page editor in a pull request of its own. It can start now, and should be merged
before #7327. What it needs before its merge stands in `review.md` under "The order".

## Open decisions (all of them in `review.md`, with costs; 2 and 6 are decided)

1. **Who checks?** Two people who have not seen the parser write about 620 new directions; a prescriber and a pharmacist
   sign the answers that differ from the release. Only the owner can name them; step 1 cannot be merged without them.
2. Decided: the older full-page editor is removed.
3. Count an as-needed drug up to its written daily maximum? Recommended, shown as "at most".
4. Save the default quantity when nobody wrote one? Recommended: none without directions; 30, marked as default, when
   only the length is missing.
5. Calculate from mg when the strength is unknown? Recommended: no. This reverses D5 in `package-info.java`.
6. Decided: this plan replaces the five-checkpoint plan.

Also open: where the 47 directions "from open-source SIG sets" come from (`RxUtilComprehensiveParserUnitTest.java:667`).

## Not done, not checked

- The last corrections of `review.md` were not read again by a second agent.
- Not run: the MariaDB integration tests (green in the CI of #7327 on this commit), the full browser suite, a Maven or
  package build, and any CI on this branch. Print, fax and HL7 output were only read in the code.
- After the licence commit the two key tests were run on compiled classes, not through Maven: the same rows fail as before
  it, with the parser of this branch and with that of #7327.
- `6 capsules, 3 AM and 3 PM x 7 days` (in `review-7327.tsv` and `development.tsv`) was left open by the second reader.
- The licence check is careful reading, not legal advice; decision 21 has four questions for a lawyer.
- The prescriptions of Goud 2019 and RxSig hold dates and names: never copy them here. 693 rows of Goud were never opened
  and can serve once as a last test.
