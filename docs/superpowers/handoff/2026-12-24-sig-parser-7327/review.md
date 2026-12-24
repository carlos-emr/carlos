# Review of pull request 7327: every finding

Pull request: carlos-emr/carlos #7327, commit `8dcc5dd73f`, compared with `release/2026.08` at `43a1cdf8fb`. Date: 24 December 2026. The release branch has moved once since then (`b2a365c5d6`, #7453). That change touches no prescribing file and merges without a conflict.

This file holds every finding with its examples, the state of 163 points of the other reviewers, the whole plan, the decisions, the sources and what was not checked. The short version is `README.md` beside this file. "You" is the project owner, "I" the session that made the review.

**How to read it**

- "The reader" is the new parser in the package `prescript.sig`.
- Examples are written `directions` then *pull request | release (right answer)*. Some show only the part of the directions that matters. "none" means that no quantity is suggested. On the release "none" usually means that the provider's default quantity, 30, is saved without a notice. Where the release asks for clearer steps or for the eye, its page refuses the save.
- The ratings weigh the harm and how common the wording is. **Critical**: ordinary wording saves a wrong number, name or end date, and nothing on the card shows it. **High**: the same in less common wording, a prescription that cannot be saved or renewed, or a gap that lets such errors through unseen. **Medium**: a right number is lost, the wording is rare, the harm needs another step, or it costs work later. **Low**: small or already visible.
- The letters: S is saved data and the card, P is reading the directions, D is design, tests and documents. In each part the findings stand by rating, then by number; P28 stands with the saved data. To find one, search for its number with a full stop, such as `P13.`
- "Second check" is the verdict of a second agent that tried to refute the finding. "Confirmed in part" means that the core held and a detail did not; the text above it is already corrected. Where the only second check rated a finding lower, I took its rating. All critical and high findings have a second check except D9.
- "Tried" means that the repair was built in a copy outside the repository and measured there. Nothing of it is in the code. "The joined repairs" or "the joined copy" is most of these repairs put together, `tried-repairs.patch`.
- "The head" is the pull request. `L120` is line 120 of the file or class named before it. "The listed directions" are the 133 directions with the errors of this review.
- "The answer key" is a set of 8,657 directions with a worked-out answer. It stands on the unmerged branch `claude/festive-euler-mxlvhz` (`fb826259e9`). No clinician has checked these answers.

## The numbers behind the verdict

"Withheld" means that the right number exists, but none is shown. "Rightly blank" means that there is no right number and none is shown. For the answer key it means only that the key says none: in 810 of the 2,547 rows that count as rightly blank on the pull request, the second reader of the key has a number (D10).

| Measured on | Release | Pull request | With the joined repairs |
| --- | --- | --- | --- |
| 601 everyday directions, written and answered before any code was opened. Read right: quantity (or rightly blank), frequency and length | 341 | 523 | 532 |
| The same, what is saved: the right quantity, or rightly none | 249 | 529 | 531 |
| The same: no quantity found, so the default of 30 is saved | 300, no notice; for 173 of them the directions give another number | 44, with a notice | 44, with a notice |
| The same: none, although one can be counted | 0 | 20 | 17 |
| The same: a wrong quantity (on the pull request only parts of a millilitre, rounded up) | 13 | 4 | 5 |
| The same: the save is refused | 39 | 4 | 4 |
| The same: the right end date on the saved row | 437 | 529 | 553 |
| 8,657 directions of the answer key: right, rightly blank, withheld, wrong | 3,013, 1,701, 2,722, 1,221 | 6,027, 2,547, 30, 53 | 5,984, 2,505, 73, 95 |
| 300 real US prescriptions (Goud 2019): quantity suggested | 63 | 248, one wrong | 250, two wrong |
| 29,705 published texts, the corrected list that should be merged: right, wrong | 37, 3 | 757, 54 | 760, 25, and 1 not reviewed |
| 37,511 published texts, the list as it stands on the branch: right, wrong | 53, 7 | 839, 186 | 843, 28, and 1 not reviewed |
| 1,576 schedules, made by a program and counted day by day: right, withheld, wrong | 386, 425, 765 | 1,338, 103, 135 | 1,473, 103, 0 |
| 1,647 more schedules: right, rightly blank, withheld, wrong | 186, 175, 836, 450 | 1,212, 150, 142, 143 | 1,462, 162, 10, 13 |
| 30 sentences that change the count, added to 10 directions at 5 places (1,500 texts): a number is still shown | 714 | 274 | 137 |
| The same, only where the sentence stands in front (300 texts) | 54 | 158 | 58 |
| 54 harmless remarks, 10 directions, 5 places (2,700 texts): right, withheld, wrong | 1,850, 755, 95 | 2,442, 254, 4 | 2,322, 374, 4 |
| 312 fresh directions, answered before the run: right, rightly blank, withheld, wrong | 95, 40, 151, 26 | 221, 44, 33, 14 | 232, 47, 26, 7 |
| 133 directions listed with the errors of this review | 17, 41, 59, 16 | 8, 0, 13, 112 (3 of them crashes) | 50, 44, 34, 5 |
| 146 further errors that were not on the list I repaired | 37, 13, 76, 20 | 2, 0, 17, 127 | 37, 9, 30, 70 |
| 119 directions whose tests the pull request dropped | 1, 3, 104, 11 | 99, 14, 6, 0 | 96, 14, 9, 0 |
| 116 renewals with changed directions: the right new quantity is saved | 52 | 104 | 106 |
| The 14 tests in the review of 23 December | not run | 6 pass | 14 pass |

What the table says:

- On ordinary directions the pull request is far better than the release.
- The 53 "wrong" rows of the pull request in the answer key are all rows where the key says none. For 45 of them another reader worked out the same number, so most of them are probably right (D10).
- In the second set of schedules (1,647) some answers depend on your decisions. 150 schedules end in the middle of a week, such as `Take 1 tab daily 5 days a week for 10 days`. The set accepts none and the highest number, here 8, which the answer key has for the same course (decision 14). All three versions show none. Of the 143 wrong numbers of the pull request, 14 are wrong only when whole doses are counted (decision 3), and 12 belong to cycles whose days lie after the written length.
- In 45 of the 1,500 texts the added sentence changes nothing (`Or as needed` after `prn`), so 33, 17 and 15 of the numbers shown there are right.
- The release leaves more wrong numbers when a sentence changes the count. The pull request is worse only where the sentence stands in front of the directions (P60).
- The joined repairs are no finished work: of the 127 wrong numbers that were not on my list 70 stay wrong. That is why the plan asks for a new blind set before the merge.
- The repairs take 43 right numbers of the answer key away, because a remark was not understood (`1 tab daily x 30 days. Reduce sun exposure`), and add 42, 38 of them because of decision 3.

The joined repairs do not contain the repairs of S5, S6, S10, S20, P42 and P58, which were tried on their own. They change 53 files (+1,920 −355 lines) and 98 of the 6,680 unit tests of the package `prescript`.

**The history matters too.** All nine versions of the reader were compiled and run on the same texts. The first one gave all 8,657 answers of the key. The commit `a84e1b3e57` (23 December, 08:23 UTC) raised the wrong numbers on the corrected list from 36 to 54 and the right ones only from 756 to 759; on the longer list the wrong ones went from 40 to 186. Nothing in the pull request showed it, because the answer key and the recorded answers are on another branch. That is why the plan starts with merging that branch into #7327.


## Saved data and the card

### S1. A drug picked from a generic row is saved, printed and re-prescribed under DrugRef's example brand

**Critical**, new on the PR (8dcc5dd73f).

Examples (PR | release (right)):

- pick LORAZEPAM 0.5MG TABLET -> saved brand and first text line ATIVAN 0.5MG | LORAZEPAM 0.5MG TABLET
- AMOXICILLIN 500MG CAPSULE -> NOVAMOXIN 500MG | AMOXICILLIN 500MG CAPSULE
- 13,713 of 23,614 generic rows in DrugRef have an example product that shares no word with the generic (METFORMIN: GLUCOPHAGE, RAMIPRIL: ALTACE)
- print, fax, medication list and the HL7 order read the same two fields (read in the code, not printed)

Cause: RxWriteScript2Action.updateSaveAllDrugsLocked L2019-2026 with matchesCardName L1880: the submitted name is compared with drugPrescribed (what the card shows), so brandName keeps dmono.getProduct() from createNewRxLocked L1233; pinned by RxWriteScript2ActionCardCorrectionUnitTest L3287

Repair: One effective line in the matchesCardName branch (+5 -1), tried: set the brand name to the submitted name before `continue`. The pinned test has to be turned round

Second check: confirmed. With the repair the saved name and the printed text equal the release, on the server and in the browser. One of 554 card tests fails, because it expects the wrong name. The reader is not touched, so no quantity can change.

Repeated by me: yes: whole card, real action, both versions.

### S2. A count written in the directions (#30, Mitte 90, disp 90) without a length beside it saves no length: the end date is the start date, the drug leaves the active list and the interaction check the next day

**Critical**, new on the PR.

Examples (PR | release (right)):

- `Take 1 tab PO daily #30` saves 30 without a length, end date the same day | 30, 30 D (30 D)
- `Mitte 90` 90, none | 30, 30 D (90 D); `BID, disp 60` 60, none | 30, 15 D (30 D); `BID x 4 doses` 4, none | 30, 15 D (2 D)
- 70 of 105 everyday ways to write a count are read, and all 70 lose the length
- 88 of 8,657 key rows lose a length that can be worked out; in the everyday rounds 43 of 1,529
- the release ends `1 tab PO daily #30` after 30 days only because its default quantity of 30 happens to fit; it reads no written count (`#60`, BID: 30 tablets, 15 days)

Cause: RxWriteScript2Action L1439-1457 (`counted` skips deriveDurationFromQuantity), SigAnswerComposer.places() returns 0 when reading.dispensed() != null, RxUtil.wholeDurationUnits L746-776 `sites == 0 -> null`

Repair: One rule for the length, tried for S2, S7, S8 and S9 together (+143 -12 lines): the sum of the written steps, or the longest whole time that the quantity covers, counted forward by the same counter. Not solved by it: counted as-needed and weighed drugs (`1 tab tid prn #45`, `Apply bid, 60 g`) still end on the first day without a notice, as on the release; the card has to say that they have no length

Second check: confirmed by two agents. All 88 rows of the key with a written count and no length get a length. 86 are right. Two are used only on some days (`while flow is heavy, max 5 days per period`, `on camp and sleepover nights only`) and should stay without one. Examples: `#30` 30 days, `BID disp 60` 30 days, `1-2 tabs BID #60` 15 days, weekly `#4` 4 weeks, `1 tab q6h prn #30` none. A bare number for puffs, sprays or drops gives none. No quantity changes.

Repeated by me: yes: saved rows with end date, both versions.

### S3. A name typed or corrected last makes the next save fail with 409 "another window changed this patient's draft"

**High**, new on the PR.

Examples (PR | release (right)):

- custom drug: directions, then name, save, quantity 20, save -> 409 STALE_RX_STASH | saved with 20
- also names with a line break and directions beginning with the drug name

Cause: RxWriteScript2Action.matchesProductCalculation L1887-1898 compares texts; after a save `special` holds name + directions + footer; productChanged is never reset

Repair: Reset the mark after a save, accept the raw text, compare names without line breaks: +7 -3 lines, tried. In the end one revision of the card decides

Second check: confirmed. In the browser all these saves work as on the release. Only the intended refusal stays: a typed quantity that is not calculated yet. All 686 card tests pass, and so do 26 save and rollback tests with a database.

Repeated by me: yes: whole card, real action, both versions.

### S7. Cyclic schedules save no length for a typed or default quantity (the release saved a wrong one)

**High**, new on the PR for `21 days on, 7 days off`.

Examples (PR | release (right)):

- `Take 1 tab daily 21 days on, 7 days off`, 84 typed: no length, ends today | 21 D (112 D)

Cause: DispenseCalculator.isConvertible L87-89 excludes every cycle; SigAnswerComposer.places() 0 for days off and cycles

Repair: Part of the one rule for the length; tried: 21, 63 and 84 tablets give 28, 84 and 112 days

Second check: one agent confirmed it, one agent confirmed it in part. 21 days on and 7 days off: the default 30 gives 37 days, 21 tablets 28 days, 63 tablets 84 days, 84 tablets 112 days. `3 weeks on 1 week off #63` gives 84 days.

Repeated by me: yes, the saved row.

### S8. The length of the finished steps is saved as the length of the whole treatment, also for complete courses

**High**, new on the PR.

Examples (PR | release (right)):

- `Take 1 tab daily for 7 days, then 2 tabs daily`, 180 typed: 7 D | save blocked (93 D)
- `1 tab BID x 7 days then 1 tab daily x 5 doses` 19 for 7 D | save blocked (12 D)
- `Vancomycin 125 mg QID x 14 d, BID x 7 d, OD x 7 d, every other day x 4 doses, every 3rd day x 5 doses` 86 for 28 D | save blocked (51 D)
- the key's length column repeats the reader: 66 rows hold the partial length as right

Cause: SigAnswerComposer.length L310-311 sums the steps that have a length

Repair: Part of the one rule for the length; a step written in doses counts as the days those doses take (`1 tab BID x 7 days then 1 tab daily x 5 doses` 12 days), tried; 9 tests and about 66 length cells of the key pin the partial length

Second check: confirmed by two agents, one rated it medium. With the repair `1 tab daily for 7 days, then 2 tabs daily` has no length without a quantity, and 93 days with 180 tablets. `2 tabs today, then 1 tab daily` with 30 typed gives 29 days, `10 mg q6h x 4 doses then 5 mg q6h x 8 doses` 3 days. No quantity changes. Nine test cases expect the partial length and have to change, and so do the lengths of about 66 rows of the key. Small loss: `1 tab BID x 7 days. May take 2 tabs at bedtime` gets no length.

Repeated by me: yes, saved rows of both versions.

### S18. Renewing a prescription without a change, or using a favourite, replaces the recorded length by quantity divided by daily dose; a pack count then gives 0 to 3 days and the drug leaves the active list

**High**, already in the release; the PR adds nasal sprays and ear drops.

Examples (PR | release (right)):

- {INHALER} `2 puffs BID x 90 days`, quantity 1: first save 90 D, unchanged renewal 0 D, end = today | the same (90 D)
- {OPHTHALMIC SOLUTION} `1 drop OU QHS x 90 days`, quantity 2.5: 90 D -> 1 D | the same
- {SPRAY} `2 sprays each nostril daily x 90 days`, quantity 1: 90 D -> 0 D | stays 90 D
- the other way round with refills: `1 tab po daily x 90 days`, 30 tablets, 2 repeats: first save ends after 270 days, the renewal after 90 | the same (90 both times)
- of 14 renewals of this kind that were tried, 11 change the length | 7

Cause: RxWriteScript2Action L1486 calls deriveDurationKeepingRecordedCourse (L1489-1504) for every card whose length is not marked as given; a stored row never has that mark (RxPrescriptionData L374); the release has the same code at L1414-1450

Repair: Keep the recorded length where the card is made (4 lines in RxUtil.normalizeCarriedQuantity after L691), and do not multiply a written length that the quantity with its refills already covers (9 lines, RxPrescriptionData.calculatedCourseEnd). Only together: the first alone moves the right end date of a renewal with refills from 90 to 270 days. Both tried; no unit test and none of the 601 everyday directions change; the guard of S4 has to come first

Second check: confirmed. The saved rows of both versions were compared again, and the repair was run through the real save action.

Repeated by me: yes: whole card, real save, both versions, with and without the repair.

### S19. Eye prescriptions the release saved cannot be renewed, and one of them blocks every drug renewed with it

**High**, new on the PR.

Examples (PR | release (right)):

- `1 drop OU QHS x 90 days for eye pressure` renewed: 400 AMBIGUOUS_RX_DIRECTIONS, 0 of 3 drugs saved | 3 saved
- 30 usual reasons x 4 eye directions: 52 of 120 refused | 4

Cause: RxWriteScript2Action L2213-2214 asks the eye question for every card at save, also for one that was never read again; prescribe.jsp L204 shows no question because a renewed card has none

Repair: Do not ask for a renewed card whose text is unchanged (2 lines, tried), and repair P20

Second check: confirmed. The saved rows of both versions were compared again, and the repair was run through the real save action.

Repeated by me: the refusal of the text: yes; the renewal of three drugs: another agent.

### P28. When the quantity is withheld, a half-read frequency or length still goes to the card and is saved as written

**Medium**, new on the PR.

Examples (PR | release (right)):

- `daily for 30 days, off on weekends`: frequency `2 days weekly` (the days off)
- azithromycin `days 2 through 5`: length 2 days (written)
- `1 tab daily M W Fri x 4 weeks` frequency saved as once a week | empty

Cause: SigAnswerComposer L130

Repair: A doubt names the part it concerns; that field stays empty

Second check: confirmed. The repair of P9 empties the dose of one of the four examples. The three others were not tried.

Repeated by me: partly.

### S4. The reader can throw, and nothing on the card catches it: that prescription cannot be saved

**Medium**, new on the PR (never throws is claimed).

Examples (PR | release (right)):

- {TABLET 0 mg/5 mL custom name} `Take 5 mL (5 mg) daily x 7 days` -> IllegalArgumentException | 35
- only one cause is known: a strength of zero per volume in a typed name; no exception on 46,168 known directions and 15,951 fragments

Cause: ProductStrength.perUnitOrVolume L191-209 returns before the zero checks at L120-122 and L157-159; RxUtil L795, L825, L849 call the reader without a guard

Repair: One guarded entry in RxUtil and a refused zero: 3 files, +20 -3 lines, tried

Second check: one agent confirmed it in part, one agent could not check it, one rated it high. One agent could not meet it: no exception in the 601 everyday directions, in about 27,000 other spellings of them and in the answer key, because the case needs a typed name with a strength of zero. With the repair, together with S15 and S16, all such cards can be saved. No quantity of the key or of the published texts changes, and all 1,717 unit tests of the reader pass.

Repeated by me: the exception: yes; the ways to the card were run by two other agents.

### S5. Directions typed, then Save clicked at once: the quantity that was on the screen is removed and the row is stored without one; the reason is not seen

**Medium**, new on the PR.

Examples (PR | release (right)):

- amoxicillin, default 30, `take as directed`, Save -> quantity none | 30

Cause: SearchDrug3.jsp L1749 (finishBeforeSave) sends the save as soon as the answer arrives

Repair: The save stops once when a shown quantity was taken away less than a second before: +7 lines in SearchDrug3.jsp, tried in the browser

Second check: confirmed. In the browser the first click shows `Quantity not calculated: no clear dose.` and does not save, the second click saves. Typing, waiting and then saving works as before.

Repeated by me: the server part; the page part was run by another agent.

### S6. After the upgrade a drug can stand twice in the medication list when it is prescribed again through the drug search with the same directions

**Medium**, new on the PR.

Examples (PR | release (right)):

- 28 of 80 everyday directions; 4,105 of 8,656 key rows; e.g. `Take 1 tab at bedtime` code none -> QHS
- the opposite also happens: the same drug on Mondays and the same drug on Fridays stand as one line in the current medications, where the release shows two (`Take 1 tab on Mondays x 4 weeks`, `Take 1 tab on Fridays x 4 weeks`): the stored code holds the number of days and not their names. The repair below does not cure this; it is rare

Cause: UniqueMedicationList L140-151 uses parsed values as identity

Repair: Compare the written directions without the footer: +35 -6 lines in UniqueMedicationList, tried alone, not in the joined copy: 28 of 80 becomes 0, 4,105 becomes 501

Second check: confirmed. Double entries fall from 28 to 0 of 80 chosen drugs, from 4,105 to 501 of the rows of the key and from 16,891 to 1,108 of the published texts. 84 of 86 tests of the medication list pass; the other two test the method that changes.

Repeated by me: no, by the second agent.

### S9. For weekday schedules the saved length depends on what was typed before

**Medium**, new path on the PR.

Examples (PR | release (right)):

- `Take 1 tab BID Mon Wed Fri`: 24 typed -> 4 W; 25 then 24 typed -> none

Cause: RxWriteScript2Action L1514-1523 stores the unit of a failed calculation

Repair: Part of the one rule for the length: the unit always comes from the schedule

Second check: confirmed. With one rule for the length 24 tablets give 4 weeks, and 25 give 4 weeks whatever was typed before. All 692 card tests pass.

Repeated by me: no, by the second agent.

### S11. A quantity that a person typed, or that was used last time, is replaced by a calculated one without a word

**Medium**, already in the release, made worse.

Examples (PR | release (right)):

- the same product picked again, last time quantity 1: `Inhale 2 puffs BID x 30 days` 120 | 120; `2 sprays in each nostril once daily x 30 days` 120 | 1; `Insert 1 applicatorful nightly x 7 days` 7 | 1; `1 tab daily x 84 days`, last time 100: 84 | 84
- 100 typed, then `with food` added to `1 tab BID x 10 days`: 20 | 20

Cause: RxCardQuantityResolver.settle L45-65 returns as soon as the directions gave a number; RxUtil.findDuration L515-545 (from RxWriteScript2Action L826-832) overwrites the carried number before the card is drawn

Repair: A number typed on this card stays and the card says `the directions come to 24`; so does a recorded number that never matched its directions, such as 1 inhaler. In a renewal whose directions are changed the quantity is counted again. Tried: of 116 such renewals 106 get the right new quantity (#7327 104, the release 52), the other 10 keep the recorded number because the new directions give none. Three tests that pin the replacement change

Second check: confirmed. Tried on the server, not in the browser: a typed 45 stays when the directions become `Take 500 mg TID x 8 days`, and the card says that the directions come to 24. Inhalers, sprays and bottles keep their 1.

Repeated by me: yes.

### S12. Editing dose, frequency or length in their own fields changes neither quantity nor notice; choosing the dosage form recalculates nothing

**Medium**, already in the release.

Cause: RxWriteScript2Action.updatePropertyLocked L1635-1769 answers without quantity, reason or notice; the dosage-form list in prescribe.jsp has no request

Repair: Say it, do not recount: the quantity still agrees with the printed words. In the end state a field that contradicts the words is refused or empty

Second check: confirmed in part. 45 of 257 tried combinations gain the line. No number and no saved row changes. All 686 card tests pass.

Repeated by me: no.

### S13. No quantity, zero and cleared are not the same thing everywhere: Qty:0 is printed on some paths, a cleared default comes back after a reload

**Medium**, partly new.

Examples (PR | release (right)):

- `Apply to affected area BID x 14 days` saved without a quantity, the same cream picked again: 0, printed `Qty:0 Repeats:0`
- saved as 0 in 54 of 308 card transitions | 72; 12 with the tried fixes

Cause: calQuantity "0" = keep; quantity text "0" with stored null

Repair: A value with a source: none, default, counted, typed, recorded, cleared

Second check: confirmed. With the small repairs 12 of 308 tried cards are saved as `0`, before it was 54. The 12 are renewals of rows that already have 0 recorded. A cleared default stays cleared after a change of product and after a redraw. Three of 686 card tests expect the old behaviour.

Repeated by me: yes.

### S14. The full-page editor rewrites the dose: one press of "RD" turns 20 mg into 2 mg

**Medium**, already in the release.

Examples (PR | release (right)):

- drug of 10 mg picked on the prescribing page, `20 mg BID x 10 days`, `RD` pressed: the text becomes `2 mg BID for 10Days` | the same (20 mg)
- `5 mg daily x 7 days` becomes `1/2 mg OD for 7Days`; `250 mg TID x 7 days` {250 mg/5 mL} becomes `5 mg/5mL TID for 7Days` | ` mg/5mL TID for 7Days`
- a drug picked in the editor itself has no unit there: `2 BID for 10Days`
- of 864 plain schedules 712 agree with the server; in 60 the server gives none and the page one dose, in 92 the page gives no suggestion; never two different numbers
- the most ordinary wording too: with a 10 mg drug `Take 1 tab BID x 10 days` becomes `Take 1 MG BID for 10Days`, on both versions; the changed dose of the 250 mg/5 mL liquid is new on the pull request

Cause: WriteScript.jsp L886-996 joins the number of tablets with the unit of the strength; L325-470 repeats the arithmetic of the server

Repair: Remove the editor (its own pull request)

Second check: confirmed in part. The error was replayed in the browser on both versions. The repair was not tried, because the plan removes the page.

Repeated by me: yes, in the browser, both versions.

### S16. `1 tab or 1/2 tab` is treated as a mistyped range and the save is refused

**Medium**, new on the PR.

Examples (PR | release (right)):

- `Take 1 tab or 1/2 tab at bedtime prn` -> policy message, blocked | saved
- typing 0.5 and 1 into the fields does not lift the block

Cause: DoseParser L416

Repair: `or` between two amounts is a range in either order: 3 lines, tried, no key row changes

Second check: confirmed by two agents. `1 tab or 1/2 tab ... prn` is saved with a dose of 0.5 to 1. No quantity of the key or of the published texts changes, and no test expects the old behaviour.

Repeated by me: yes (card tool).

### S17. What was ignored is never shown; the guide says every unread word is named; the notice stands far from the field and does not say what to do

**Medium**, new on the PR.

Examples (PR | release (right)):

- 31 % of the key rows and 21 % of the published directions with a number ignore some words; the guide promises that every word is understood

Cause: ParsedSig keeps only the first doubt and only when there is no number; the notice stands 112 px above the quantity field and is not linked for screen readers

Repair: Return the skipped words with positions and show them at the quantity

Second check: one agent confirmed it, one agent confirmed it in part. The notice on the card does give a reason, but it does not say what to do. An unknown word after a complete direction is let through on purpose (rule `word-not-understood` of the key).

Repeated by me: no.

### S20. An eye direction that is clear but cannot be counted cannot be saved at all, and a typed quantity does not answer the question

**Medium**, already in the release, some wordings new.

Examples (PR | release (right)):

- `Instill 1 drop in both eyes q2h while awake x 2 days, then q4h while awake x 5 days` with 5 typed: refused | refused
- `Instill 1 drop OU every 2 hours during the day x 7 days`: refused | 168 saved
- the same words for a tablet or an ear are saved with a blank quantity

Cause: ten doubts carry an eye question: SigDoubt L99-132 and L178; QuestionResolver L83-84

Repair: Ask only where two readings exist (OD, two doses, reversed range, contradicting totals); otherwise a blank quantity with a reason (10 lines, tried alone, not in the joined copy)

Second check: confirmed. The examples were run again. The repair was tried alone and is not in the joined copy.

Repeated by me: partly (the refusal).

### S21. Two providers can get each other's default quantity

**Medium**, already in the release.

Examples (PR | release (right)):

- A (default 30) picks a drug while B (default 100) picks one: A saves 100 tablets, 100 days | the same
- the open tracker #7483 names the same field (P2-407) and a second fault beside it: an empty stored default (P2-405). On the pull request `Take 1 tab BID` is then saved without a quantity and without a length

Cause: static field RxUtil L67, written by RxWriteScript2Action L810-825 and read later in the request at RxUtil L1453

Repair: Keep the value in the request and pass it on; delete the static field (about 14 lines, tried). Decide what an empty stored default means: 30 or none

Second check: confirmed. The saved rows of both versions were compared again, and the repair was run through the real save action.

Repeated by me: read; run by another agent with two requests at the same time.

### S23. A custom note with a written count cannot be saved

**Medium**, already in the release.

Examples (PR | release (right)):

- note `Take 1 tab BID x 15 days. Dispense 30 tabs`: HTTP 500 INCOMPLETE_RX_SAVE, no reason shown | the same
- `Continue as before. Mitte 30 tabs` the same

Cause: RxWriteScript2Action L2206 sets the quantity to null, which becomes 0, and RxPrescriptionData.Save L2447 compares 0 with the written 30

Repair: `rx.leaveQuantityBlank()` in L2206: 1 line, tried

Second check: confirmed. The saved rows of both versions were compared again, and the repair was run through the real save action.

Repeated by me: yes.

### S24. A length typed into its field is saved without a unit, so the drug ends today

**Medium**, already in the release.

Examples (PR | release (right)):

- `Take as directed`, 14 typed as length: `14` without a unit, end = start | the same

Cause: RxWriteScript2Action L1522; prescribe.jsp L463-474

Repair: A length without a unit is not saved; the field sends both

Repeated by me: yes.

### S26. Doses that differ within a day get no length from a quantity

**Medium**, already in the release.

Examples (PR | release (right)):

- `Take 1 tab in the morning and 2 tabs at bedtime`, 90 typed: no length | no length (30 D)

Cause: SigAnswerComposer.places returns 0 when a step has no single amount

Repair: Part of the one rule for the length

Second check: confirmed. The saved rows of both versions were compared again, and the repair was run through the real save action.

Repeated by me: no, by the second agent.

### S10. `prn` after a remark is not stored and the drug gets a fixed length

**Low**, new on the PR.

Examples (PR | release (right)):

- `Take 1 tab q8h, do not drive, prn anxiety` not as needed, 10 D | as needed, no length
- in the answer key 1 of 8,657 rows has this defect

Cause: IN_A_NOTE has no as-needed rule

Repair: +6 lines in 2 files, tried alone, not in the joined copy; needs one more look at what follows, or `monitor BP, prn Ativan` becomes as needed

Second check: one agent confirmed it, one agent confirmed it in part. The wordings with a comma are repaired, the two without a comma are not. No row of the key changes. 86 of 37,511 published texts change from regular to as needed; all of them say as needed. No quantity changes.

Repeated by me: no.

### S15. A custom note is asked dose questions that stop the save

**Low**, new on the PR.

Examples (PR | release (right)):

- custom note `Instill 1 drop OU BID x 7 days. Dispense 60 drops` blocks | saved

Cause: SigAnswerComposer L133-141

Repair: A note drops only the question about the total number of drops, every other question stays: 2 lines, tried

Second check: confirmed. The note is saved, and the question whether `OD` means the right eye or once a day stays. All 1,717 unit tests of the reader pass, and no quantity changes.

Repeated by me: yes.

### S22. The messages that stop a save are English in all five languages

**Low**, already in the release.

Cause: SigClarification L33-50 and RxInstructionPolicy L217-254 hold the text; the 26 new notices are translated

Repair: Codes in the answer, texts in the five bundles

Repeated by me: no.

### S25. Clearing the directions puts the default 30 on the card without a word

**Low**, new on the PR.

Examples (PR | release (right)):

- `1 tab BID x 10 days` 20, directions deleted: 30 saved, no dose | 20 stays

Cause: RxCardQuantityResolver.settle, default branch

Repair: No default without directions

Repeated by me: yes.

### S27. Small leftovers in saved text

**Low**, mostly already in the release.

Examples (PR | release (right)):

- a blank quantity leaves the line `Repeats:0`, which the medication list does not recognise (new)
- the name line is doubled when a saved card is changed, opened again and saved (both)
- `1 drop OU BID (28 drops)` cannot be saved, `(30 drops total)` can (both)

Cause: UniqueMedicationList.java:67; RxUtil.trimSpecial L1381-1428

Repair: With the one object for the card: directions, name and footer are never read back from one text

Repeated by me: no, by the agent that found it.


## Reading the directions

### P1. A weekday, a day off or "N days a week" becomes the dosing schedule of the drug in many places of the text

**Critical**, new on the PR.

Examples (PR | release (right)):

- `Take 1 tab daily x 4 weeks, weekends off`: 8 | none (20)
- `... Check BP 3 days per week` x 12 weeks: 36 | 84 (84)
- `Take 1 tab BID for 7 days from Monday`: 2 | none (14)
- methadone weekend carries 24 | none (84)

Cause: ScheduleRules.schedule L141-181, SigStepComposer.combine L588, Schedule.onDaysOf L808-837, LeftoverRules.anyOtherWord L187-212, NoteParser.date L287-295; for `Check BP 3 days per week` CourseRules.cycle L88-104, which also stands in the list of rules for notes (SigPhraseParser L114)

Repair: A note never sets the schedule; an unattached weekday withholds

Second check: confirmed by two agents. Of 19 wrong directions of this kind 7 become right, 11 are withheld and 1 stays wrong (`on workdays`). `after dialysis on MWF` is withheld too, where 12 and 28 were both accepted. No further row of the key is lost.

Repeated by me: yes.

### P2. A change of dose, a second step or a further dose is dropped as a remark when its verb is not on a word list

**Critical**, new on the PR.

Examples (PR | release (right)):

- `go up by 1 tab every week x 4 weeks`: 28 | none (70)
- `do not crush, 2 tabs at HS x 30 days`: 30 | none (90)
- `Same at supper` 30 | none (60)
- `double on Sundays` 28 | none (32)
- `at bedtime x 30 days, take 2 if not sleeping` 30 | none (60)
- further examples from the last check, wrong on the pull request and with the joined repairs: `Take 1 tab PO bid for 1 wk, skip a week, then repeat 1 tab bid for 1 wk` 14 (28); `1 tab daily x 30 days, no tablet on dialysis days` 30 (none); `Take 1 tablet daily for 10 days. Take twice as much on the first day.` 10 (11); `Skip the first dose tomorrow. Take 1 tab BID x 7 days` 14 (none); `1 tab daily for 30 days. For the first week use only half.` 30 (27)
- repaired or blank with the joined repairs: `Take 2 teaspoonfuls q4-6h if needed, no more than 8 teaspoonfuls in 24 hours, for 4 days` 240 (none; 160 only if you agree with decision 3); `1 tab daily x 14 days, give 14 + 2 extra` 14 (16); `1 tab daily x 2 weeks. After that double it for another 2 weeks.` 14 (42); `Take 1 tablet BID for 10 days. Finish with 1 tablet daily for 4 more days.` 20 (24)
- `Take 1 tab daily x 4 weeks. Do not take on Sundays` 28 | none (24)

Cause: NoteRules.advice L438-467, restOfNote L256-285, lateLength L158-178, SeparatorRules L120-142, ConditionParser.change L237-254, SigPhraseScan.add L158-162

Repair: An amount, frequency, day or change word outside a named note withholds

Second check: confirmed by two agents. Two versions were tried. The stricter one leaves none of 21 wrong directions of this kind (4 right, 17 withheld) and stops 46 of all 112 wrong ones. It costs 45 of 6,027 right rows of the key (0.75 %) and gives no new wrong number. Of 116 wordings that it had never seen it stops 63 (54 %), the milder version 38 (33 %).

Repeated by me: yes.

### P3. `then` followed by an open or differently worded step loses the step

**Critical**, new on the PR.

Examples (PR | release (right)):

- `0, 2 and 6 weeks, then every 8 weeks`: 3 | none
- `then go to 1 tab daily` 56 | none
- `then stay on 1 tab daily x 7 days` 14 | none (21)

Cause: For the series: SigStepComposer.add(Schedule) L463 against combine L581; CourseCalculator L188, 258. For `then go to` and `then stay on`: NoteRules.advice L438-467 takes `go` and `stay` for advice (SigVocabulary.ADVICE L116-122), and SigPhraseParser.mentionsDosing L224-230 therefore raises no doubt

Repair: `then` starts a new step when a dose or a frequency follows, and an open step withholds. `then return to clinic`, `then go for blood work` and `then hold` keep their number

Second check: confirmed by two agents. With the second agent's own repairs of P3 to P7 (a separate copy, not the joined repairs) no quantity of the key changes. 151 of 153 changed published texts belong to this group, all from a number to none. Of 39 directions that must not change 37 stay right and 2 are withheld.

Repeated by me: yes.

### P4. A day number or a point in time is counted as a length

**Critical**, mostly new on the PR.

Examples (PR | release (right)):

- `day 1 through day 21`: 1 | none (21)
- `until day 5` 1 day
- `until 36 weeks`: 504 | 504 (none)
- azithromycin: `Take 2 tablets on day 1, then 1 tablet daily on day 2 through day 5`: 3 and 2 days | none (6 and 5 days)
- `400 mg QD, from 14 weeks` 98 | none (none); still 98 with the joined repairs, and the French example is still 252
- `1 comprimé par jour de 12 à 36 semaines` 252 | none (none)

Cause: OccasionRules.preposition L260-275 passes over `until`, `through` and `from` without a doubt. Then CourseRules.numberedDays L214-236 reads `day 5` as one day, and CourseRules.course L405-415 reads `36 weeks` as the length. CycleParser L391-427 and NumberedWeekParser L141-168 know only `-` and `to` as words for a range

Repair: A day stays a day; one notion of a range with one word list

Second check: confirmed by two agents, one rated it high. No row of the key changes. Two published texts change: `days 1 to 14 ... day 15 through day 42` from 44 to 98, which is right, and `WEEKS 1 TO 4 AND 17 TO 20` from 2 to none.

Repeated by me: yes.

### P45. The French verb `Donner` (give) is corrected to the English word `dinner` and adds a dose at supper

**Critical**, new on the PR.

Examples (PR | release (right)):

- `Donner 1 co le matin x 90 jours` 180, twice a day | none (90)
- `Donner 1 capsule le matin x 30 jours` 60 | none (30)
- `Donner 5 mL le matin x 30 jours` 300 | none (150)
- `Donner 5 mL BID x 10 jours` none, `two ways` | none (100)
- Donnez, Prendre, Administrer: right

Cause: MisspeltWords L45-47 and 76-103 mends any unknown word one letter away from a known one; FrenchWords L106 knows only prendre

Repair: One line in FrenchWords for the verbs of giving; later: no correction of a word that belongs to the other language

Second check: confirmed. The examples were run again on both versions; the checker had worked out the right answers before.

Repeated by me: yes.

### P46. A count written after a dose in mg is taken as the dose and multiplied

**Critical**, new on the PR, the release was right.

Examples (PR | release (right)):

- `500 mg BID, 14 caps, 7 days` {500 mg} 196 | 14 (14)
- `500 mg TID, 21 caps x 7 days` 441 | 21 (21)
- `500 mg BID, 20 tabs, 10 days` 400 | 20 (20)
- `70 mg weekly, 4 tabs, 4 weeks` 16 | 4 (4)
- `500 mg BID, 14 caps` dose 14 stored | dose 1
- `disp 14 caps`, `#14`, `mitte 14`: right

Cause: RepeatedDoseResolver L299-306, L335-345 (joinsStrength); PharmacyRules L187-257 takes a count behind a dose in mg for the supply only above 20, and only when a comma or the end of the sentence follows (`500 mg BID, 30 caps x 15 days` 900 | 30)

Repair: One line in joinsStrength (the strength must fit), 29 wrong rows of 652 become 0, no key row lost

Second check: confirmed. The examples were run again on both versions; the checker had worked out the right answers before.

Repeated by me: yes.

### P5. A schedule is kept as an average rate, so partial weeks, cycles and weeks on/off are miscounted

**High**, new on the PR for named patterns; `every 24 hours for 1.5 days` also in the release.

Examples (PR | release (right)):

- twice weekly alternate weeks 6 | none (8)
- `2 tabs every 24 hours x 1.5 days` 3 | 3 (4); `2 tabs q24h x 1.5 days` 3 | none (4)
- twice weekly 3 on 1 off x 3 weeks 5 | 6
- 135 of 1,576 counted schedules wrong (release 765); in a second set of 1,647, 143 (release 450)

Cause: Schedule L136, 664-677, 812-831

Repair: Count administrations day by day as minimum and maximum

Second check: confirmed by two agents. First day-by-day set: 1,473 right, 103 withheld, none wrong. In the second set 1,484 schedules have one right answer (for 12 of them it is none). Right or rightly blank, withheld, wrong: the count day by day (`Timetable`) 1,474, 10, 0; a smaller repair inside today's classes 1,246, 238, 0; the pull request 1,212, 142, 130; the release 198, 836, 450.

Repeated by me: yes (day-by-day count and prototype).

### P6. The written maximum is multiplied out for as-needed drugs without checking the dose, and is read without a unit or a limit

**High**, new on the PR.

Examples (PR | release (right)):

- `Take 2 tabs as needed, max 1 tab per day, for 7 days` 7 | none (none)
- max 5 tabs a day with 2 per dose 50 | none (40 only if as-needed drugs are counted in whole doses, decision 3; the key's rule today would allow 50)
- `max 4000/d` 40000 | none
- course maximum 20 tablets ignored: 28 | none

Cause: MaximumDoseValidator.upTo L137, CourseCalculator L226-234

Repair: Maximum checked first, then used in whole doses; unit required

Second check: two agents confirmed it in part. No quantity of the published texts changes. Of 64 schedules with a maximum for each day or week all 64 are right after the repair; before it 19 were wrong. To count as-needed drugs up to the maximum changes 38 rows of the key and needs your yes (decision 3).

Repeated by me: yes.

### P7. A length for the repetition is dropped (the same defect as P33)

**High**, new on the PR.

Examples (PR | release (right)):

- `21 days, then 7 days off, repeat for 3 months`: 21 | none (69)
- `repeat monthly for 6 months` 14 | none (84)

Cause: NoteRules.advice L438-467 takes `repeat` as the start of a remark, and restOfNote L256-285 passes over the length behind it. CourseParser.again L451-474 knows only `once`, `x 1`, `on day N`, and `in` or `after` some hours or days

Repair: A read phrase that is not used withholds

Second check: confirmed by two agents. No change in the key and in the published texts. All 16 tried repeated courses are right after the repair; before it 8 were wrong.

Repeated by me: yes.

### P8. In a combination product the dose is matched to whichever ingredient divides evenly, and a written strength that contradicts the product is dropped

**High**, new on the PR for the ingredient; contradicting strengths partly in the release.

Examples (PR | release (right)):

- picked amoxi-clav 875/125, `Take 500 mg BID x 7 days`: 56 saved, four tablets a dose | 14 (none)
- levocarb 25/250, `Take 100 mg BID x 10 days` 80 | 20 (none)
- amoxi-clav 875/125, `Take 1 500/125 tab TID x 7 days` 21 | 21 (none)
- `Take 5 mL (250 mg/5 mL) BID x 7 days` on a plain suspension of 125 mg/5 mL none | 70 (none), on CLAVULIN 125F 70 | 70 (none)
- of 1,580 combinations of a real two-ingredient tablet and a dose in mg, 97 get a number although the ingredients disagree

Cause: CombinationDoseResolver.resolve L68-87 keeps every ingredient of which the amount is a usual count: 500 mg is 0.57 of the amoxicillin and exactly 4 of the clavulanate. Written strengths are passed over in OccasionRules L63-80, DoseParser L137-160, RemarkRules L93, LeftoverRules L60

Repair: Ingredients from the largest down, and one class that compares every written strength with the product. The fix first proposed in the reviews (exactly one ingredient explains the amount) does not cure the amoxi-clav case

Second check: one agent confirmed it, one agent confirmed it in part. Tried on 352 pairs of sister strengths from 52 product families: accepted pairs that contradict the product fall from 1,054 to 7, wrong quantities for `Take <main ingredient> mg` from 40 to 21. Rows that name the product's own pair keep their answer. Accepted concentrations that contradict the product fall from 589 to 203 of 613; the rest fit a usual volume, because DrugRef drops the real one. No row of the key changes.

Repeated by me: yes, with a real save.

### P9. A pack size in front of the verb or of a dose in brackets is multiplied as the dose

**High**, new on the PR.

Examples (PR | release (right)):

- `30 g. Apply BID x 7 days` {CREAM} 420 | default 30 kept (30 g)
- `454 g apply BID x 14 days` 12712 | none
- `17 g take daily x 30 days` 510, right (a dose before the verb exists)
- `Apply 15 g (2 pumps BID) x 7 days` {CREAM} 210 | none (none); still 210 with the joined repairs

Cause: SigStepComposer L126-131: an amount in front of the verb stays the dose; ProductDoseResolver.ofStrength L207 has no limit for grams, ofCount L386-392 none for mL

Repair: A doubt for `apply` above 5 g or `take` above 30 mL in front of the verb; the rule "an amount before the verb is a pack" would withhold right doses

Second check: confirmed by two agents. All 7 wrong directions of this kind give none. The tried doses that rightly stand before the verb do not change. One row of the key changes. Not repaired: `30 g rub in BID x 7 days` 420, `250 mL gargle QID x 7 days` 7000, `Apply 15 g (2 pumps BID) x 7 days` 210. Not changed: `Apply 30 g BID x 14 days` 840. The release gives the same and the answer key takes such a dose as right, so it is a question for the two people who sign (decision 1).

Repeated by me: yes, with a real save.

### P11. The strength number of a brand name is taken as a count of patches or tablets

**High**, new on the PR.

Examples (PR | release (right)):

- `Butrans 10 patch weekly x 12 weeks`: 120 | none (12)
- `VALIUM 5 TAB daily x 30 days` 150 | none (30)
- `fentanyl 12 patch q72h x 30 days`: 120 | none (10); `Take 1 tab of ROBAXACET-8 CAPLET daily x 30 days` 240 | 30 (30)
- 1,297 real products, `<name> <number> <unit> daily x 30 days`: wrong 553, with the fix 43

Cause: ProductNames.isPartOfName L267-283 and endOfWholeName L164-190: the name is removed and `5 tab` stays

Repair: A number that equals the strength on file, after the name and before a unit, belongs to the name

Second check: confirmed by two agents. Tried on 1,297 real product names. `<name> <number> <unit> daily x 30 days`: 553 wrong before, 43 after. With a verb: 537 before, 42 after. `Take 1 <name> <number> <unit> daily`: 8 right before, 1,127 after. Lost: a bare `12 patch daily` without a name. Not repaired: names with CR, XR or ODT before the number (`XELJANZ XR 11 tab daily` 330). No row of the key changes.

Repeated by me: yes.

### P12. Ranges across two units lose the upper end; a bare number after a spoon loses the spoon

**High**, spoons new on the PR; ranges over mg and g already in the release.

Examples (PR | release (right)):

- `500 mg-1 g TID prn x 10 days` 30 | 30 (60)
- `Take 1 tsp in the morning and 2 at bedtime x 7 days` 49 | none (105)

Cause: DoseParser.afterStrength L355-375 and alternative L415-427 want the same unit on both sides; DoseParser.bareDose L585-609 and Dose.inUnitOf L105-116

Repair: Convert within one measure; a bare number after a spoon counts spoons

Second check: one agent confirmed it, one agent confirmed it in part. `500 mg-1 g`, `500 mg to 1 g`, `0.5 g-1000 mg`, `500 mcg-1 mg` and `0.1 mg-200 mcg` are right, and so are 12 directions with spoons. `875 mg-125 mg` and `100 mg-25 mg` still name one tablet. For injections such a range is withheld. No row of the key changes.

Repeated by me: yes.

### P13. `#n` is taken as the quantity even where it is the number of a dose, or the dose itself

**High**, new on the PR.

Examples (PR | release (right)):

- `dose #2` -> 2 | none
- `Give injection #3 today` 3 | none
- `Take #2 tabs BID x 7 days` 2 | none (28)

Cause: PharmacyRules.dispensed L76-130 takes the number behind `#` as a count. Its exceptions (L45-47, L117, L263-277) do not cover `dose`, `injection` or a verb such as `Take`. SigAnswerComposer.quantity L180-185 then gives this count although no dose was read

Repair: Tried: after the name of a thing that is numbered one by one (dose, injection, patch, bottle and so on) `#n` is no count, and in `Take #2 tabs BID` it is the dose (+23 -3 lines in PharmacyRules). A bare `#60` after the directions stays the count

Second check: one agent confirmed it, one agent confirmed it in part, one rated it medium. No wrong number in the directions of this group, in the control set and in a set kept apart. Three rows of the key change; in all three the key contradicts its own rule `written-count`.

Repeated by me: yes.

### P14. Eye directions: the site of a repeated dose is lost, `BE` and `RE` in capitals and `(dry eyes)` are read as sites, two doses for one eye are added, ordinary French rows cannot be saved

**High**, new on the PR.

Examples (PR | release (right)):

- `1 drop BID x 7 days (1 drop each eye)` 14 | blocks (28)
- `(dry eyes)` 240 | 120
- `1 goutte OU 2 fois par jour` blocks | saved
- `1 DROP QHS X 90 DAYS. BE CAREFUL WHEN DRIVING` 180 | 90 (90); in small letters 90. One of the open SpotBugs alerts stands on this line (`SiteParser.java:356`)

Cause: RepeatedDoseResolver L317-326, 388-401; PlaceRules L306-307; SiteParser

Repair: One comparison of repeated doses (same, completes, contradicts); sites need a dose or a preposition

Second check: confirmed by two agents. All examples with brackets are right, and `1 drop OU BID x 7 days for eye infection` can be saved (28). No row of the key changes. 4 published texts get the right number, 168. Not repaired: `Take 1 tab OU 2 tabs PO daily x 10 days` is blocked (very rare), and `1 DROP RE PRN` loses the route.

Repeated by me: yes (most).

### P15. A first or loading dose is lost unless it uses one of a few words

**High**, new on the PR.

Examples (PR | release (right)):

- `Take 1 tab right away then BID x 7 days` 14 | none (15)

Cause: SeparatorRules.then L62-84 closes a step whose dose has no frequency yet and raises no doubt; the composer then gives the next frequency to this first dose

Repair: See P2 and P3

Second check: confirmed by two agents. Eight wordings of this kind are withheld, `now` and `at once` stay 15, and no row of the key is lost. 139 published numbers of the kind `300 mg at 0, 2, 6 weeks, then every 8 weeks` are withdrawn; the pull request counts only the loading doses there.

Repeated by me: yes.

### P20. A reason that names the organ is read as a second place: the save is blocked and quantity and route are gone

**High**, new on the PR.

Examples (PR | release (right)):

- `1 drop OU BID x 7 days for eye infection` blocked | 28, OU
- `1 drop in right eye TID x 7 days for eye pain` blocked | 21, OD
- `4 drops in both ears BID x 7 days for ear infection` none | 56 (112; the release counts one ear)

Cause: SiteParser L203 takes `for` as a preposition of a place; PlaceRules L299-307 looks for the complaint only when the preposition was read before

Repair: `for` + organ + further word is a reason; a known place wins

Second check: confirmed.

Repeated by me: yes; cause read.

### P21. A line break inside a phrase ends the sentence

**High**, new on the PR.

Examples (PR | release (right)):

- `Take 1 tablet daily x 3<line break>months`: 3 | 90
- `Take 1 tablet BID x 7 days then 1<line break>tablet daily x 7 days` 28 | 21 (21)
- 4,650 key rows wrapped at 40 columns: 43 % lose the quantity, 2 % get another number; release 2 % and 0.15 %

Cause: SigTokens.endsSentence L172-174, SeparatorRules.sentenceEnd L48

Repair: Decide the meaning of a line break once, before the grammar

Second check: confirmed.

Repeated by me: yes; cause read; the share was counted by another agent.

### P23. After `Start`, a fraction or a range is read as a date and the first step disappears

**High**, new on the PR.

Examples (PR | release (right)):

- `Start 1/2 tab daily for a week then 1 tab daily for 3 weeks` 21 | none (25)
- `Start 1/2 tab daily x 14 days`: all fields empty | OD, 14 D

Cause: NoteParser.date/numericDate L287-315

Repair: No date when a dose unit follows; a step without a dose is a doubt

Second check: confirmed.

Repeated by me: yes; cause read.

### P29. A limit after a condition is swallowed: the drug counts as once a day

**High**, new on the PR.

Examples (PR | release (right)):

- `Take 1 tab if needed, no more than 4 per day, for 10 days` 10 | none (40)
- `Take 1 tab if anxious, no more than 2 per day for 30 days` 30 | none (60)
- `Inhale 2 puffs if wheezing, no more than 8 per day for 30 days` 60 | none (240)
- `Take 1 tab at bedtime if needed, no more than 3 nights per week, x 4 weeks` 4 | none (12)
- `Take 1 tab q6h if needed, no more than 3 in 24 hours, x 10 days` 40 | none (none; 30 only if you agree with decision 3)
- with `prn` instead of `if needed`: 40, right
- grid of 5,400 directions: 609 wrong numbers

Cause: ConditionParser.condition L113: `than` within five tokens after `if`/`when` makes `no more than 4` a level like `BP more than 140`; the left-over `per day` is read as once daily

Repair: End the search at the end of the clause, never accept `than` after `no more`/`less`; read every form of a limit in one place

Second check: confirmed.

Repeated by me: yes; cause read.

### P30. `Dispense 90-day supply` followed by an ordinary word gives the number of days (or months) as the count

**High**, new on the PR.

Examples (PR | release (right)):

- `Take 1 tab BID. Dispense 90-day supply for travel` 90 | none (180)
- `Dispense 3-month supply for travel` 3 | none (180)
- `Dispense 90-day supply please` 90 | none (180)
- `Dispense 90-day supply in blister packs` 90 | none (180)
- suspension, `5 mL BID. Dispense 30-day supply for travel` 30 | none (300)
- `Dispense 90-day supply` alone: 180, right

Cause: CourseParser.supplied L203-216 refuses the length, then PharmacyRules.dispensed L118 tries the next meaning, a count; SupplyParser.dispensed L343 sees the hyphen instead of `day`

Repair: A number in front of a unit of time is never a count; a refused length withholds

Second check: confirmed.

Repeated by me: yes; cause read.

### P31. Words after `on` or `during` that limit the days are dropped, the drug counts every day

**High**, new on the PR for `at bedtime`; for daily, BID, TID also in the release.

Examples (PR | release (right)):

- `Take 1 tab at bedtime on M W F x 4 weeks` 28 | none (12)
- `Take 1 tab daily on M W F x 4 weeks` 28 | 28 (12)
- `Take 1 tab at bedtime on weeknights x 4 weeks` 28 | none (20)
- `daily on T Th S x 4 weeks` 28 | 28 (12)
- `Take 2 tabs TID during menses x 3 months` 540 | 540 (none)
- `on MWF` 12, right
- `M W F` with blanks, `BID on M W F` 56 | 56 (24), `daily M W F x 4 weeks` none | 28 (12); with signs (`M/W/F`, `M-F`, `MWF`, `Mon Wed Fri`) right on the PR

Cause: OccasionRules.preposition L260-274: after dose and schedule each of 32 prepositions opens a remark and everything after it is skipped without a trace

Repair: Accept day letters with a blank between them, also `M W Fri`, `M to Friday`: 13 changed lines in SigLexer.dayLetters, tried, no key row changes. Any other text after `on` or `during` that is not read withholds the number; this second half is not in the joined copy (`on weeknights` stays 28, `during menses` 540)

Second check: confirmed in part. Only letters with blanks between them are misread. The other spellings are right, see the last example.

Repeated by me: yes; cause read.

### P32. `x 5 doses per day x 7 days` is counted as 5 doses and then 7 daily doses

**High**, new on the PR.

Examples (PR | release (right)):

- `Take 800 mg q4h x 5 doses per day x 7 days` 12 | none (35)
- `q8h x 3 doses daily x 7 days` 10 | none (21)
- `5 times daily x 7 days` 35, right

Cause: SigStepComposer.combine L606: a schedule after a dose count opens a new step without `then`

Repair: A new step only after `then` or a new sentence; `N doses per day` is a rate

Second check: confirmed.

Repeated by me: yes; cause read.

### P33. `repeat monthly for 3 months` counts one course only (the same defect as P7)

**High**, mostly new on the PR.

Examples (PR | release (right)):

- `Take 2 caps BID x 7 days, repeat monthly for 3 months` 28 | none (84)
- `daily for 5 days, repeat monthly for 6 months` 5 | none (30)
- `repeat every month for 3 months` 84, right
- `1 tab daily x 7 days, then stop for 14 days, repeat cycle 4 times` 7 | blocked (28, or 35 if the first course is not one of the 4)
- `1 tab BID x 5 days, omit 9 days, 3 cycles` 10 | 10 (30)
- `1 patch weekly for 3 weeks, omit 1 week, repeat 3 times` 3 | 3 (none; it can mean 9 or 12)

Cause: CycleParser.repeatedEvery L488 refuses the adverb, NoteRules.advice L438 drops the clause as a note about refills

Repair: `repeat` + schedule is a cycle or a doubt, never a note

Second check: confirmed.

Repeated by me: yes; cause read.

### P35. A dose and its own split are added; the split of the written dose is withheld

**High**, new on the PR.

Examples (PR | release (right)):

- `Take 2 tabs BID, 1 in the morning and 1 at bedtime x 30 days` 180 | none (60 or 120)
- `..., 1 in the morning and 1 in the evening, x 30 days` 180 | 120
- `Take 1 tab twice daily, one in the morning and one in the evening x 7 days` none | 14 (14)
- `Take 1 tab TID - 1 with each meal x 7 days` none | 21 (21)

Cause: RepeatedDoseResolver.overlap L433-461 compares pairs, never the split with the whole

Repair: Compare all timed doses together with the written dose: equal is the same thing said twice, anything else a doubt

Second check: confirmed.

Repeated by me: yes; cause read.

### P37. Alternating between two places is counted as both places

**High**, new on the PR.

Examples (PR | release (right)):

- `1 spray daily alternating between nostrils x 30 days` {NASAL SPRAY} 60 | 30 (30)
- `1 drop BID alternating between eyes x 7 days` 28 | 14 (14)
- `alternating nostrils` 30, right

Cause: PlaceRules.alternatingSites L128-141 returns after `alternating between`, so `nostrils` is read as both nostrils

Repair: 5 lines in 2 files, tried: 0 key rows change

Second check: confirmed. The examples were run again on both versions, and the repair on the joined copy.

Repeated by me: yes.

### P40. A length after "take with food / meals / water" is dropped, the card says there is no length and saves the default quantity

**High**, new on the PR.

Examples (PR | release (right)):

- `1 tab BID, take with food for 10 days` 30 tablets, 15 days saved, notice `Default quantity: no length of treatment.` | 20, 10 days (20)
- `1 tab TID. Take with meals for 14 days` 30 | 42 (42)
- `..., take with food x 10 days` and `1 tab BID with food for 10 days` 20, right

Cause: NoteRules.otherInstruction opens a note at `take`; NoteRules.lateLength L158-178 accepts `for` only after handling verbs; RxCardQuantityResolver.settle L54-57 then fills in the default because `only the length is missing`

Repair: A note that cannot last (meals, water, handling) hands its length to the drug (22 lines, tried, 0 key rows lost)

Second check: confirmed. The examples were run again on both versions, and the repair on the joined copy.

Repeated by me: yes: whole card, real save, both versions.

### P47. A bare number after two or three named times of day is read as days

**High**, new on the PR.

Examples (PR | release (right)):

- `1 tab am and pm x 60` 120, 60 days | none (none: 60 tablets or 60 days)
- `1 tab morning, noon and night x 90` 270 | none (none)
- `1 tab BID x 60` none, right

Cause: CourseRules L630-635 hands only the last schedule phrase to CourseParser.periods L183-194

Repair: 9 lines, withheld in all cases, no key row changed

Second check: confirmed. The examples were run again on both versions; the checker had worked out the right answers before.

Repeated by me: yes.

### P48. The size of a tube or bottle written after the directions is taken as the dose

**High**, new on the PR.

Examples (PR | release (right)):

- `Apply BID, 30 g x 2 weeks` {CREAM} 840 | none (30 g)
- `Apply to scalp BID, 60 mL, 2 weeks` {LOTION} 1680 | none (60 mL)
- `Apply to scalp BID, 60 mL` dose 60 stored | dose empty

Cause: SigStepComposer L240-245 raises the doubt and the amount still becomes the dose; PharmacyRules L241-257 has no limit for mL on the skin

Repair: Return after the doubt and a limit of 15 mL for creams and lotions (about 5 lines); no key row lost

Second check: confirmed. The examples were run again on both versions; the checker had worked out the right answers before.

Repeated by me: yes.

### P52. A drug name that starts with a digit is split and multiplies the dose

**High**, new on the PR.

Examples (PR | release (right)):

- `3TC 150 mg BID x 30 days` {TABLET 150 mg, 3TC 150MG} 180 | none (60)
- typed `5-HTP 100 mg`, `5HTP 100 mg daily x 30 days` 150 | none (30)

Cause: SigLexer.endOfToken L175-190 splits `3tc` into `3` and `tc`, ProductNames.endOfName L140-160 removes only `tc`

Repair: Five lines in ProductNames; key unchanged

Second check: confirmed in part. The numbers hold. The title or one example was wrong and is corrected above.

Repeated by me: yes.

### P54. When `and` is missing, the meal doses are lost beside `HS`, and the bedtime dose after named times

**High**, new on the PR.

Examples (PR | release (right)):

- `1 tab AC HS x 10 days` 10, once a day | none (40)
- `1 tab with meals, at bedtime x 10 days` 10 | none (40)
- `1 tab morning, noon, evening, bedtime x 10 days` 30 | none (40)
- `1 co matin, midi, soir, HS x 10 jours` 30 | none (40)
- `ac and hs`, `TID AC & HS`, `before meals and at bedtime` 40, right

Cause: Schedule.namesTimesOf L717, SigStepComposer.addsBedtimeToMeals L668: only `and` joins the bedtime dose

Repair: A list of times of the day needs no `and`

Second check: confirmed in part. The numbers hold. The title or one example was wrong and is corrected above.

Repeated by me: yes.

### P55. A remark in brackets is dropped even when it changes the count

**High**, new on the PR.

Examples (PR | release (right)):

- `every 4 hours (while awake) for 30 days` 180 | none (none); still 180 with the joined repairs
- `daily (do not take on Sunday) x 14 days` 14 | none (12)
- `daily (take 2 on day 1) x 7 days` 7 | none (8)
- found on a real US prescription: the only wrong number in 300

Cause: For `(while awake)`: SeparatorRules.openingBracket and RemarkRules.remarkInBrackets stand before the rule about waking hours. The two others are read as a note, and NoteRules.restOfNote L256-285 passes over their day and number, as in P2

Repair: The inside of a bracket is read by the same rules; only a named remark is dropped

Second check: confirmed in part. The numbers hold. The title or one example was wrong and is corrected above.

Repeated by me: yes.

### P59. A date or a note about the course in front of or after the directions changes the schedule or adds a dose

**High**, new on the PR.

Examples (PR | release (right)):

- `Take 1 tab PO BID x 7 days, until seen on Friday` 2 | none (14 at most, or none)
- `Day 3 of 10. Take 1 tab PO BID x 7 days` 2 | 14 (14)
- {TABLET 25 mg} `Take 2 tabs PO QHS, replaces metoprolol 25 mg twice daily, for 30 days` 120 | none (60)

Cause: the weekday, the day number and the replaced drug are read as part of this course

Repair: The word check of P1: a word that no reading used stops the number

Second check: confirmed in part. The numbers hold. The title or one example was wrong and is corrected above.

Repeated by me: yes.

### P60. A warning that stands in front of the directions is ignored

**High**, partly new.

Examples (PR | release (right)):

- `Hold the bedtime dose. Take 1 tab PO BID x 7 days` 14 | 14 (none)
- `May increase to 3 per dose after 1 week. Take 1 tab PO BID x 30 days` 60 | 60 (none); the other way round none | 60
- `Take 1 tab TID x 7 days, omit the noon dose with a full glass of water` 21 | 21; without the water none | 21
- 30 sentences that change the count, at 10 directions each: put in front, the PR still shows a number in 158 of 300 texts, the release in 54; put at the end as a sentence of their own 19, the release 165

Cause: IN_A_DIRECTION and IN_A_NOTE hold different rules; before the first dose the PR takes unread words for the name of the drug (SigPhraseScan.hasStarted)

Repair: A finished sentence in front of the first dose that adds, leaves out or changes doses withholds the number; tried (49 lines): 119 fewer numbers, no change in the answer key, the published texts, the everyday set or 120 harmless texts. `omit the noon dose with a full glass of water` stays wrong

Second check: confirmed in part. Counted again without two sentences that may leave a number. The figures above are the corrected ones.

Repeated by me: yes, both versions.

### P63. Everyday package wording right after the frequency is read as a dose, blocks the save or empties the card

**High**, new on the PR.

Examples (PR | release (right)):

- `2 puffs QID prn x 1 inhaler` saves and prints Qty:2 | Qty:30 (1 inhaler or none); `1 tab BID x 1 pack`, `1 tab daily x 1 box` and `1 tab BID x 1 refill` give 1
- `1 drop OU BID x 1 bottle`, `1 drop OU QHS x 2.5 mL`: the save is refused | saved
- `1 tab BID x 60 tabs` no quantity, no dose, no frequency, ends today | 30, 15 D (60, 30 D)
- `1 tab daily x 28 days x 1 refill` none | 28 (28)
- neither the key nor the published texts hold such a direction

Cause: CourseParser.java:409-442 (any known word may follow `x 1`); PharmacyRules.java:136 and :187 ask for a comma, a full stop or a bracket in front

Repair: +14 -5 lines, tried: 25 of 25 wrong numbers go, 3 of 46,168 known rows change and all three to the right count

Second check: confirmed. The examples were run again on both versions, and the repair on the joined copy.

Repeated by me: yes, saved rows of both versions.

### P64. A pharmacy count with its period is counted as a further step

**High**, new on the PR.

Examples (PR | release (right)):

- `1 tab BID x 10 days. 20 tabs/10 days` 420 | 20 (20)
- `1 tab BID x 7 days, 14 tabs for 7 days` 210 | 14 (14)
- `... every 4 hours as needed x 28 days. 15 tabs/2 weeks` 1596 | 336 (none), a published wording
- `1 tab q6h prn, disp 20 x 30 days` 120 | none (none)
- of 3,300 directions with a correct supply note the PR gets none right: 1,360 wrong numbers, 1,940 withheld

Cause: ImpliedPartResolver L145-151 (a later part takes over the frequency) and SupplyParser.isPart L406-407

Repair: An amount with its period is what is handed out: compare it, never add it: 45 lines, tried, no known answer changes

Second check: confirmed. The examples were run again on both versions, and the repair on the joined copy.

Repeated by me: yes.

### P65. A reader stops in the middle of a measure and leaves the unit to the next one

**High**, new on the PR.

Examples (PR | release (right)):

- `Take 1 tab BID until day 14` 2 | none (28), the same as in P4
- `Take 1 tab TID up to day 10` 3 | none (30), the same as in P4
- `Take 1 tab BID. Dispense 90-day supply for travel` 90 | none (180), the same as in P30
- on a computed grid of 4,184 wordings the PR gives 700 wrong numbers

Cause: CourseParser.supplied L212-216, ConditionParser.condition L113, and the rule loop, which takes a rule that fits only the start

Repair: A check at the border between two phrases (46 lines) and 7 lines in the two readers, tried: 700 wrong numbers become 0, right ones rise from 1,972 to 3,256

Second check: confirmed. The examples were run again on both versions, and the repair on the joined copy.

Repeated by me: yes, examples.

### P10. A correct concentration in brackets after a volume is refused, the notice says the strength does not match, and the dose is saved as 0

**Medium**, new on the PR.

Examples (PR | release (right)):

- `Take 10 mL (125 mg/5 mL) BID x 7 days` on 125/5: none | 140 (140)
- `7.5 mL (250 mg/5 mL) TID x 10 days` on 250/5: none | 225 (225)

Cause: DoseParser.bracketed L455-493 stores 125 mg as the strength beside the dose and skips `/5 mL`

Repair: One line: a concentration is no strength of the dose; together with the comparison of P8

Second check: confirmed by two agents, one rated it high. The product's own concentration in brackets is right in all 580 tried cases, before it was 530. No row of the key changes. 15 cases lose their number because the strength is written for another volume (charcoal 50 g, syrups of 30 mg in 10 mL).

Repeated by me: yes.

### P16. Parallel courses joined by `with`, `also` are read one after the other

**Medium**, new on the PR.

Examples (PR | release (right)):

- `1 tab TID x 10 days with 1 tab at bedtime x 30 days`: 40 days | 10

Cause: OccasionRules.preposition L260-275 passes over `with`, LeftoverRules.anyOtherWord L187-212 over `also`. Without `and` SigStepComposer adds the two lengths

Repair: Parallel steps

Second check: confirmed by two agents. All five wordings give 60 and 30 days, the one with a maximum is withheld. No row of the key is lost.

Repeated by me: yes.

### P17. French: a word with a typographic apostrophe no longer withholds; `à prendre avec de l'eau` drops the length; `!` and `?` do not end a sentence (P41)

**Medium**, new on the PR.

Examples (PR | release (right)):

- `1 co d’emblée puis BID x 7 jours` 14 | none

Cause: SigPhraseParser.addUnknownWord L182; SigTokens L172-174

Repair: Normalise apostrophes first; end sentences at ! and ?

Second check: one agent confirmed it, one agent confirmed it in part. Both wordings with a typographic apostrophe are withheld, like the straight spelling. All tried rows with `!` and `?` are right. No row of the key is lost.

Repeated by me: yes (part).

### P18. A dose per weight written with a number or in words is counted as a flat dose

**Medium**, new on the PR after `Give`, and for a dose in mg of a liquid; otherwise also in the release.

Examples (PR | release (right)):

- `Give 5 mL/10 kg TID x 3 days` 45 | none (none)
- `Take 5 mL per 10 kg q6h x 3 days` 60 | 60 (none)
- `Give 10 mg per kilogram TID for 10 days` 6 | none (none)
- ribbons and applications are counted on purpose (docs/sig-parser.md L163)

Cause: OccasionRules about L260 treats `per` as any preposition; NoteParser.perBodyWeight L131-145 knows only a unit right after `per`

Repair: One function for kg, lb, m2 and the written-out words

Second check: one agent confirmed it, one agent confirmed it in part. All 24 tried wordings per weight are right or withheld, before it was 18. The three published numbers of this kind are withdrawn; all three were wrong. No row of the key changes.

Repeated by me: yes.

### P22. `at every 8 hours` is read as once a day at 8 o'clock

**Medium**, new on the PR.

Examples (PR | release (right)):

- `Take 1 tab at every 8 hours for 5 days` 5, OD | 15, Q8H

Cause: DayTimeParser.afterPreposition L184 skips `every` after `at`

Repair: Do not skip `every` before a number with an hour word

Second check: confirmed.

Repeated by me: yes; cause read.

### P24. Single letters become weekdays

**Medium**, new on the PR.

Examples (PR | release (right)):

- `1 GTT BID X 1W, R EYE` 1 | 14
- `on m, w, fri x 4 weeks` 4 | none (12)

Cause: SigLexer.dayLetters L600-629

Repair: A letter with a number in front is a unit; a partly read list is a doubt

Second check: confirmed.

Repeated by me: yes; cause read.

### P25. `x 7/7 days` is read as one day

**Medium**, new on the PR.

Examples (PR | release (right)):

- `Take 1 tab BID x 7/7 days` 2 | 14
- `x 6/52 weeks` none | 84

Cause: CourseParser.shortForm L163-178 (unitFollows)

Repair: Accept the short form when the unit repeats it

Second check: confirmed.

Repeated by me: yes; cause read.

### P26. An unread word before an organ of a pair halves the number

**Medium**, already in the release.

Examples (PR | release (right)):

- `2 sprays in ea nostril daily x 30 days` 60 | 60 (120)

Cause: LeftoverRules.anyOtherWord L198

Repair: An unread word in front of an organ is a doubt; know `ea`

Second check: confirmed.

Repeated by me: yes.

### P27. Clear everyday wording loses the quantity the release had

**Medium**, new on the PR.

Examples (PR | release (right)):

- `Take 1 SL tab BID x 28 days` none | 56
- `Take 1 ODT tab BID` none | 56
- `x 30 days for BP 130/80` none | 30
- `Take 2 tabs (2) BID x 28 days` none | 112
- `1 extended release tablet daily x 30 days` none | 30 (30)
- `one (1) delayed release capsule Twice a Day x 30 days` none | 60 (60)

Cause: LeftoverRules L187; AmountParser

Repair: A route or form word may stand between number and unit; a repeated number in brackets agrees

Second check: confirmed. Seven everyday directions become right: 24 were withheld before, 17 after. Three rows of the key change, two of them to what the key wants. 19 of 853 affected published texts change; two of the new numbers are questionable.

Repeated by me: yes.

### P34. `10 mg per kilogram` and `1 mL per 10 kg` are counted as flat doses (the same defect as P18)

**Medium**, new on the PR after `Give`, and for a dose in mg of a liquid; otherwise also in the release.

Examples (PR | release (right)):

- `Give 10 mg per kilogram TID for 10 days` 6 | none (none)
- `Give 1 mL per 10 kg BID for 7 days` 14 | none (none)
- `mg/kg` none, right

Cause: DoseParser.isPerBodyOrTime L379: only kg, lb, m2 directly after `per`

Repair: `per` with anything that is not a known time, dose or meal withholds

Second check: confirmed, one rated it high.

Repeated by me: yes; cause read.

### P36. Two clock times are read as one when the length is written 10/7

**Medium**, new on the PR.

Examples (PR | release (right)):

- `Take 1 tab at 0800h and 2000h x 10/7` 10 | none (20)
- `x 10 days` 20, right

Cause: DayTimeParser.isAnAmount L299: `x 10/7` ends the list of times

Repair: One method for `a length stands here`

Second check: confirmed.

Repeated by me: yes.

### P38. The container a dose is taken from is read as a second dose

**Medium**, new on the PR.

Examples (PR | release (right)):

- `Instill 1 drop from 1 vial in each eye BID x 7 days` save refused | 28 (28)
- `Take 5 mL from 1 bottle BID x 7 days` none | 70 (70)
- `Take 1 tab from 1 blister pack daily x 30 days` none | 30 (30)

Cause: BesideDoseRules.givenWith L56-73 skips an article after `from` but not the number one

Repair: 3 lines in 1 file, tried; in the joined copy the drops and the liquid are right, the blister pack is still blank

Second check: confirmed. The examples were run again. The repair is partly in the joined copy.

Repeated by me: yes.

### P41. `!` and `?` do not end a sentence, which can drop a whole second dose

**Medium**, partly new.

Examples (PR | release (right)):

- `Take 1 tab qam x 30 days. Do not crush! Take 1 tab qhs x 30 days` 30 | none (60)
- `Take 2 tabs BID x 7 days. Do not crush! 1 tab BID x 7 days` 28 | 28 (42)

Cause: SigTokens.endsSentence L172-174 knows only a line break, `.` and `;`

Repair: one line, tried

Second check: confirmed. The examples were run again on both versions, and the repair on the joined copy.

Repeated by me: yes.

### P42. A written count is dropped after a complaint the parser does not know

**Medium**, new on the PR.

Examples (PR | release (right)):

- `Take 1 tab BID for hypertension #30` none, reason `no length` | none (30)
- GERD, UTI, depression, migraine: the same; pain, sleep, nausea, headache are read
- 36 of 54 directions with common complaints

Cause: PharmacyRules L117: the rule meant for `Tylenol #3` applies to every unknown word before `#`

Repair: Take a number behind an unknown word for a name only below 10; tried alone, not in the joined copy: all 54 counted

Second check: confirmed. The examples were run again. The repair was tried alone and is not in the joined copy.

Repeated by me: yes.

### P43. An age is read as a clock time and a length

**Medium**, new on the PR.

Examples (PR | release (right)):

- `Take 1 tab at 2 to 4 months` 120 | none (none)
- `at 4 to 6 weeks` 42 | none (none)

Cause: DayTimeParser L109 takes `at 2` as two o'clock, `to` is passed over, `4 months` becomes the length

Repair: three lines, tried, key and published directions unchanged

Second check: confirmed. The examples were run again on both versions, and the repair on the joined copy.

Repeated by me: yes.

### P49. Usual endings withhold a number the release had

**Medium**, new on the PR.

Examples (PR | release (right)):

- `1 cap TID, 21 caps x 7 days` none | 21 (21)
- `5 mL TID, 150 mL x 10 days` none | 150 (150)
- `1 tab daily x 90 days, R 3`, `rep x 3` none | 90 (90)
- `1 tab daily 90 days R3` none | 90 (90)
- `1 cap QID 5 days - skin infection` none | 20 (20)
- `1 tab BID for a full 10 days` none | 20 (20)
- `1 drop OU QID x 7 days, 5 mL` none | 56 (56 drops or 5 mL)

Cause: PharmacyRules L200 allows only an end, a full stop or a comma behind a count; closed word lists in PharmacyRules L281-305, CourseParser L214 and L337, DispenseCountParser L92, SupplyParser L300

Repair: One condition for the count before a length (270 of 326 right, 0 wrong); more words for refills

Repeated by me: yes.

### P50. `j` for jours is not known, and one unknown French word withholds the whole direction

**Medium**, a gap in the French reading; the release gives none too.

Examples (PR | release (right)):

- `1 co BID x 10j` none | none (20)
- `1 co die x 30 j` none | none (30)
- finir, rincer, insomnie, infection urinaire, renouveler withhold; the same remarks in English pass

Cause: FrenchWords L46-62, L96; SigPhraseParser L156, L174-190 (documented in docs/sig-parser.md L327, L616)

Repair: Three lines for `j`; about 20 remark words; how strict the rule is, is decision 8

Repeated by me: yes.

### P53. The form in a typed drug name is not read, so millilitres become tablets

**Medium**, mostly already in the release.

Examples (PR | release (right)):

- typed `Amoxicillin suspension`, `Give 250 mg TID x 10 days` 30 | none (none)
- typed `Betaderm cream`, `Apply 1 BID x 10 days` 20 | 20 (none)
- typed `PEG 3350 powder`, `17 g daily x 30 days` none | 30 (510)

Cause: SigParser L61 takes only the recorded form; newCustomDrugLocked leaves it blank

Repair: Read the form from the typed name, whole words only (23 lines): 26 of 37 right becomes 36

Repeated by me: no.

### P56. Permission to take more is ignored when it is a range or stands in brackets

**Medium**, mostly already in the release.

Examples (PR | release (right)):

- `1 tab BID x 5 days. May take 1-2 extra if needed` 10 | 10 (none)
- `2 puffs BID x 30 days. May take 1-2 extra puffs prn` 120 | 120 (none)
- `May take 1 extra` none | 10, right; in brackets `1 tab BID x 5 days (may take an extra tab at bedtime)` 10 | 10 (none)

Cause: NoteRules.advice L438-467

Repair: The rule `dose-may-change` for every wording of more doses

Repeated by me: yes.

### P57. A length together with the number of doses withholds the quantity

**Medium**, new on the PR.

Examples (PR | release (right)):

- `1 tab BID x 10 days (20 doses)` none | 20 (20)
- `1 tab daily x 7 days (7 doses)` none | 7 (7)

Cause: CourseRules.countOfDoses

Repair: Compare the two; equal counts agree: 3 lines, tried

Second check: confirmed. The examples were run again on both versions, and the repair on the joined copy.

Repeated by me: yes.

### P58. Steps that repeat keep the length of one round

**Medium**, new on the PR.

Examples (PR | release (right)):

- `2 tabs daily x 7 days, then 1 tab daily x 7 days, 3 cycles` 63 for 14 days | 21 for 14 days (63 for 42 days)
- `21 days, then 0 tablet for 7 days, 3 cycles` 63 for 28 days | blocked (84 days)

Cause: CourseCalculator.total multiplies the doses and not the days

Repair: 1 line, tried alone, not in the joined copy

Second check: confirmed. The examples were run again. The repair was tried alone and is not in the joined copy.

Repeated by me: yes.

### P61. Small words are misread: `OD` in front of a written maximum, `now` after `then`, `os` and `ou` in small letters

**Medium**, new on the PR.

Examples (PR | release (right)):

- `1 drop left eye QID x 1 week, BID x 1 week, OD x 1 week. Maximum 4 per day` 56 | none (49); without the maximum 49
- `1 tab BID x 7 days then now take 2 tabs BID x 30 days` 135 | 134 (134)
- `1 drop in each eye bid x 7 days then instill 1 drop os, daily x 3 days` 34 | 31 (31) when the card has no form, or `SOLUTION`, `LIQUID` or `SUSPENSION`; with `DROPS` 31
- `5 mg/ml ou 2 drops bid x 7 days` 28 | 56 (56) with the same forms; with `DROPS` or with `OU` 56

Cause: SiteParser.od L400-424 takes the `per day` of the maximum as a second frequency of the same step, so `OD` becomes the right eye. `now` counts as one more dose. On a card without a dosage form `os` in small letters is an unknown word, and `ou` is read as the French `ou` (or)

Repair: A written maximum does not turn `OD` into the right eye; `now` directly after `then` is no dose; `os` and `ou` beside drops name an eye, whatever the form on the card, but `1 ou 2 gouttes` stays 1 or 2 drops. Not in the joined repairs

Repeated by me: yes.

### P66. A schedule that is written somewhere else does not stop the number

**Medium**, partly new.

Examples (PR | release (right)):

- `1 tab TID x 28 days. See attached taper` 84 | 84 (none)
- `Take 2 tablets by mouth at bedtime x 28 days. Follow written taper instructions` 56 | none (none)

Cause: the remark rules claim the text

Repair: A closed list of whole remarks; none of them may claim extra, more, taper, titrate, schedule, instructions, max, or a number behind # or =

Repeated by me: yes.

### P67. Limit words that are not on every list are passed over

**Medium**, partly new.

Examples (PR | release (right)):

- `1 tab q4h prn. Max #5 per day x 28 days` 168 | none (none; 140 only if you agree with decision 3)
- `no greater than 5 tablets per day` and `MDD=5` 168 | 168 (none; 140 only if you agree with decision 3)
- `1 tab q6h prn for up to 15 doses x 28 days` 112 | none (15)

Cause: SupplyParser.afterMaximumWords L142-170 and its neighbours keep lists of their own

Repair: One list of words for a limit; a limit that is named and not read gives no number

Repeated by me: yes.

### P19. Time grows faster than the square of the length

**Low**, new on the PR.

Examples (PR | release (right)):

- `½` x 1,000 / 2,000 / 4,000 / 8,000: 34 / 138 / 871 / 4,467 ms
- ordinary directions: median 0.12 ms

Cause: SigPhraseScan.last L390, isScheduled L454 walk back over all phrases for every token

Repair: Remember the last phrase of each kind, or change the claim

Second check: one agent confirmed it in part, one agent could not check it. The longest of the 601 everyday directions has 100 characters. No answer changes. Time for 8,000 characters after a direction: half signs 2,507 ms before and 100 after, `(1` 1,036 and 62, `a ` 807 and 429, which still grows. A first version made another text slower, so the growth test has to come with the repair.

Repeated by me: no.

### P39. Small losses: `in L eye` loses the side; `RFU 293` and `Reason for use code 293` take the quantity away

**Low**, new on the PR.

Examples (PR | release (right)):

- `1 drop in L eye BID x 7 days` route empty | OS
- `1 tab po daily x 90 days RFU 293` none | 90 (90)

Cause: NoteParser.afterMeasure L184-197 reads L as litres; the limited-use rule knows only `LU Code: n`

Repair: one line; one rule

Repeated by me: the code `RFU`: yes; the lost side: another agent.

### P44. `repeat #2` is taken as the amount to dispense

**Low**, new on the PR.

Examples (PR | release (right)):

- `Take 1 tab BID x 10 days, repeat #2` none | 20 (20)
- `refill #2` is right

Cause: PharmacyRules.registrationNumber L282-286 wants a colon after `repeat`

Repair: Treat `repeat #n` like `refill #n`

Repeated by me: yes.

### P51. Test strips lose frequency and length; some single words are unknown

**Low**, new on the PR.

Examples (PR | release (right)):

- `check BG BID x 90 days` {STRIP} no frequency, no length | BID, 90 days
- `diner` without accent, dabs, squirts

Cause: BesideDoseRules L180-206 accepts test or check only after a dose of strips

Repair: Read the two verbs as doses of strips

Repeated by me: no.

### P62. Parts of a millilitre are rounded up without a word, and the unit is missing beside the number

**Low**, already in the release.

Examples (PR | release (right)):

- `6.25 mL BID x 7 days` 88 | 88 (87.5)
- `0.2 mL TID x 14 days` 9 | 9 (8.4)
- the answer key holds the rounded number as right, the 601 everyday directions the exact one

Cause: no rule of the key speaks of rounding

Repair: A 46th rule: exact volume, with its unit

Repeated by me: yes.

### P68. A dose after the word `quantity` is taken as the amount to dispense

**Low**, new on the PR.

Examples (PR | release (right)):

- `Quantity: 1 puff` 1 | none (none)
- `Quantity: 1 teaspoon` 5 | none (none)
- 10 of the 28 published directions that stay wrong after the tried repairs are of this kind

Cause: SupplyParser takes any unit after `quantity`

Repair: A drop, puff, spray, spoon or strength after `quantity` is a dose, not a supply

Repeated by me: yes.


## Design, proof, documents and CI

### D2. The answer type cannot say what was read, assumed or skipped; units are missing beside numbers

**High**, new on the PR.

Cause: ParsedSig

Repair: The answer names its units, what was assumed (one unit for an unknown strength) and the words that were set aside; the card shows them. The part in the reader was tried: +61 -11 lines in 6 files

Second check: one agent confirmed it, one agent confirmed it in part, one rated it medium. No row of the key changes. The list of skipped words names for example `Double on day 1`, `Drop to once daily after 5 days` and `250 mg 5 mL`. Without a filter it would appear on 39 % of the calculated cards, with one on 20 %. Of 109 directions that were still wrong it shows a number, a dosing word or the assumption for 31.

Repeated by me: no.

### D4. No test on the PR notices the seven wrong answers of the review of 23 December, or their repair; the answer key exists only on an unmerged branch, uses product shapes the card never sends, does not hold the saved length, and pins at least two wrong rows

**High**, new on the PR.

Examples (PR | release (right)):

- 149 of the recorded FDA texts, whose recorded answers nobody had checked before this review, say none where the pull request shows a number (nearly all `0, 2, 6 weeks, then every 8 weeks`); 21 of them are on the shorter list that should be merged; in the answer key it is 53 rows
- repairing six of these errors (a maximum below one dose, weeks on and off, `every 24 hours for 1.5 days`, a series before a repeating schedule, `day 1 through day 5`, `max 4000/d`) changes 0 of 8,657 rows of the key

Cause: tests

Repair: Key first, with length and end date and real product shapes

Second check: confirmed by two agents. The key would notice all 245 exchanges of rules that change one of its answers, and 34 of the 50 rules that no test holds today. A test of properties finds P46 at once: 29 wrong numbers of 652.

Repeated by me: yes.

### D9. The tests have almost no independent check: most rows are answers by the author of the parser, the one generator knows two forms and no strengths

**High**, new on the PR.

Examples (PR | release (right)):

- two hours of rewordings (120,000), notes at 8 positions (30,240) and computed grids (25,551) found ten causes that 23 test files and 8,657 key rows do not hold

Cause: SigGeneratedDirectionsUnitTest L222-317

Repair: Invariants and computed grids first, examples second; one blind set kept apart; each fix brings its grid row

Repeated by me: no, read only.

### D19. Later commits undid right answers, and nothing in the pull request showed it

**High**, new on the PR.

Examples (PR | release (right)):

- the first version of the new reader (`654898148b`) gave all 8,657 answers of the key; the later commits changed 83 of them (48, 23, 1 and 11 rows), some for the better
- `a84e1b3e57` (23 December, 08:23 UTC) raised the wrong numbers on the published texts from 40 to 186 (all 37,511 texts), on the corrected list of 29,705 from 36 to 54 with 3 more right ones; the recorded answers of the answer-key branch were older and show the jump at once
- the last commit (`8dcc5dd73f`) brought S1, the picked name

Cause: the answers of the key and the recorded answers live on another branch; no job compares a commit with the one before

Repair: Merge the answer-key branch into #7327 before the next change of the reader: a trial merge has no conflict. From then on every commit shows the answers it changes

Second check: confirmed. The stored answers of all nine versions of the reader were counted again.

Repeated by me: yes: all nine versions of the reader compiled and run on every set.

### D1. 152 rules in two ordered lists decide the meaning; exchanging two of them changes a quantity for 219 pairs, and for 39 of these no test notices it

**Medium**, new on the PR.

Examples (PR | release (right)):

- at 51 % of 58,247 positions a second rule would read the text differently; 94 % of these are the last rules of the list, which claim nearly everything on purpose
- of 283 exchanges tried, 224 break a test

Cause: SigPhraseParser L57-118; the order is described in SigPhraseParser.java:33-39 and in docs/sig-parser.md

Repair: Named phases, or a test for each pair that matters

Second check: confirmed in part. Measured by taking out 152 single rules and exchanging 283 pairs, with a test run for each. The named groups were not tried.

Repeated by me: no; run by the second agent.

### D3. Quantity and length are calculated in five places, the strength is worked out in three places with two readers, 11 places interpret a frequency code, 9 a length unit

**Medium**, partly new.

Examples (PR | release (right)):

- 7 of the 11 places are export or import code that only looks for PRN and OD

Cause: The five places: CourseCalculator.amountOf L196-236, MaximumDoseValidator.upTo L126-138, DispenseCalculator L101-178, RxUtil.wholeDurationUnits L746-776, `ceilDispenseQuantity` in WriteScript.jsp L381-422. The strength: SigParser L42 and L63, ProductNames L97-100, ProductDoseResolver L105

Repair: Once each

Second check: confirmed in part. The counts are right, but the five places do different jobs and mostly agree (3,270 of 3,312 rows from quantity to length).

Repeated by me: no.

### D5. Guide, package-info and CLAUDE.md describe tests, scripts and guarantees that are not on the PR

**Medium**, new on the PR.

Examples (PR | release (right)):

- SigPinnedOutputUnitTest, SigClauseSplitter, scripts/rx/sig-base-diff.py, SigAnswerKeyUnitTest, SigLedgerUnitTest

Cause: docs/sig-parser.md L475, 777, 787-805; package-info L79; CLAUDE.md L146-149

Repair: Correct or remove

Second check: confirmed.

Repeated by me: yes.

### D6. One red check on the head comes from the pull request itself, the coverage records: 62 of 77 sources without one, 10 for classes that are gone. The Sonar gate will be red too when it runs again, because of a false alarm in `RxUtil.java`; on the head it did not run (HTTP 429). The H2 job stalls on the base branch too (3 of 36 runs there, 3 of 34 here)

**Medium**, new on the PR.

Cause: scripts/coverage/floors

Repair: Remove 10, add after the fixes; re-run two jobs

Second check: confirmed in part. Without the 10 records of classes that are gone the checker reports 99 problems instead of 126. Nothing was run again on the pull request.

Repeated by me: yes.

### D8. The rule for one unit when the strength is unknown (D5 in package-info.java) is a guess shown as a calculation; it concerns typed names only

**Medium**, in the release for plain wordings, far more often on the PR.

Examples (PR | release (right)):

- typed `Gabapentin`, `Take 900 mg TID x 30 days` 90, no notice | 90
- 383 of the 1,025 numbers on the 37,511 published texts come from it (183 of 811 on the corrected list of 29,705); the release had 8 of them
- withholding: 41 of 63 everyday directions lose a plausible number, 21 wrong numbers disappear; 144 key rows change

Cause: ProductDoseResolver.asOneUnit L286-302, fitsInOneUnit L305-311

Repair: Decision for the owner; recommended: withhold with a notice that the strength is missing

Second check: confirmed. 144 of 6,080 rows of the key with a number lose it (2.4 %); none of them names a product. The longer list of published texts loses 383 of 1,025 numbers, the corrected one 183 of 811 (decision 5).

Repeated by me: yes.

### D10. The test of the answer key compares the whole answer text, and the key records gaps as right answers

**Medium**, on the answer-key branch, which is not merged.

Examples (PR | release (right)):

- 253 rows differ from head, only 83 in the quantity
- 864 rows record `none` although the second reader has a number
- 16 of the 233 PxCorpus rows (4, 21, 45, 56, 66, 75, 101, 102, 121, 158, 192, 213, 216, 225, 229, 230) say `none` only because a word was not read: `oroken 200 1 comprimé matin et soir pendant 15 jours` is 30
- never green on its own branch (13 of 48 tests fail)

Cause: SigAnswerKeyUnitTest L67

Repair: Merge the branch (D19). Then keep the right answer and the accepted gap in separate columns, fail on wrong numbers, count gaps, compare reasons as codes; README, provenance, licences

Second check: confirmed. The counts were run again.

Repeated by me: partly.

### D11. The recorded published directions pin what the reader says today, right or wrong

**Medium**, on the answer-key branch, which is not merged.

Examples (PR | release (right)):

- two readers who saw no program answered 1,872 of the 37,511 texts, among them every text that gets a number: of 1,025 numbers of the PR 839 are right and 186 wrong; 145 of the wrong ones are one wording, `week 0, 2 and 6, then every 8 weeks`
- with the tried repairs 872 numbers: 843 right, 28 wrong, 1 not reviewed; the release gives 60 numbers, 53 right
- on the shorter list that should be merged (27,978 FDA texts and 1,727 of PxCorpus): PR 757 right, 54 wrong; with the repairs 760 right, 25 wrong; release 37 right, 3 wrong
- the files were not written again after commit `d6a72ef8bc`: 1,044 of 35,784 and 95 of 1,727 answers differ from the branch’s own reader

Cause: SigRecordedAnswersUnitTest compares the whole answer text of 37,511 rows nobody reviewed

Repair: Decided by the owner: the directions are kept, merged and used for validation. Record them again with the reader that is merged. The two readers’ answers go into a separate table for each source; a number that contradicts it fails the build until a person has decided the row

Second check: confirmed. The counts were run again.

Repeated by me: no, read only.

### D12. 121 directions that the release tests asserted are tested nowhere on head; 97 of them went from withheld or blocked to a number, without a list of reasons

**Medium**, new on the PR.

Examples (PR | release (right)):

- 119 of the 121 stand in the answer key; the other two are no directions. Of the 119 the pull request gives 99 right, 14 rightly blank, 6 withheld and 0 wrong, so merging the key brings them back

Cause: RxUtilInstrucParserUnitTest and others

Repair: Bring them back as a table: direction, release answer, answer now, reason; the clinical reviewer signs that list

Repeated by me: no.

### D13. The list of behaviour changes covers three fixes; there is nothing a clinician can sign

**Medium**, new on the PR.

Examples (PR | release (right)):

- docs/rx/sig-parser-behaviour-changes.md L3: `Clinical review pending`

Cause: the generator was removed with the first parser

Repair: Generate it from the key and its 45 written rules

Repeated by me: partly.

### D14. 85 commits hold two parsers; the second arrives in one commit of 141 files

**Medium**, new on the PR.

Cause: commit 654898148b

Repair: One squash commit when #7327 is merged (step 1). Then only the second parser enters the release branch

Repeated by me: yes (git log).

### D15. The published test directions have no licence record; six sources are clear, 15 rows and the choice of the FDA texts need a correction

**Medium**, new on the PR and on the answer-key branch.

Examples (PR | release (right)):

- clear at the source, and checked by a second agent: doseminer's own examples (MIT), HL7 FHIR R4/R5 (CC0), Karystianis 2016 and McTaggart 2018 (CC BY 4.0), NHS Dose Syntax guide (OGL v3.0), PxCorpus (CC BY 4.0), FDA adverse-event files (public domain / CC0)
- 15 rows of published-doseminer.tsv come from doseminer's list `example_cprd`, `Adapted from CPRD common dosages`: no terms of CPRD could be opened; replaced by our own wording
- the FDA script promises that nothing links a text to a report, but counts drug records: 993 of the 35,784 texts come from one single case, 7,772 from fewer than ten; 27 more are no directions (`Last Admin Date: 2024`)
- the quarters used were written nowhere; found again by calculation: 2014 Q4, 2016 Q1, 2018 Q2, 2019 Q1, 2020 Q2, 2021 Q4, 2022 Q3, 2024 Q3, 2026 Q3 explain every row
- 9 borrowed rows of review-7327.tsv stood under our own name, and 60 more rows of our own files were dosage texts of FDA reports, most of them from a single case; all 60 are written anew with other amounts, and a second reader who saw no answer worked them out again
- the PR itself calls a test table a `real-world clinical prescription SIG corpus (from open-source SIG sets)` and names no source; of its first 47 lines only three everyday sentences were found in a published set

Cause: src/test/resources/prescript/sig on the branch; scripts/rx/faers-dosage-texts.py (MIN_USES counts records); RxUtilComprehensiveParserUnitTest L667-671

Repair: Decided by the owner: keep and merge them. Done in the first commit on `claude/bold-maxwell-c8xmzb`: a REUSE.toml with every file by name, a README with work, authors, link, licence and changes, a section in docs/sig-parser.md, entries in NOTICE.md and debian/copyright, the reworded rows, and the FDA list rebuilt with the corrected script (27,978 texts). Still to do: a licence check in CI, and the source of the 47 lines

Second check: confirmed. The licences were opened again at their sources, and every borrowed row was compared with its source.

Repeated by me: yes: every licence opened at its source, the FDA list rebuilt from the nine archives, the licence check run.

### D16. The later merge into develop can drop the product-change check without an error, and #7414 calls helper methods the replacement would move

**Medium**, new on the PR.

Examples (PR | release (right)):

- two conflicts in RxWriteScript2Action; one side has the check, the other the moved block

Cause: develop moved the full-page editor block into applySelectedCardFields

Repair: A test for the product-change check before the merge; keep the helper names until #7414 is merged or change both together

Repeated by me: no.

### D17. The answer key does not hold the product shapes the card sends

**Medium**, on the answer-key branch, which is not merged.

Examples (PR | release (right)):

- 408 key rows have a strength with a volume (`250mg/5mL`), which no pick sends; 21 have the bare amount every pick sends
- the published set has no product column
- therefore neither shows P8 to P12 nor their repair

Cause: the key was built from texts, not from RxWriteScript2Action.createNewRxLocked

Repair: Rows built from the product the card really makes

Repeated by me: no.

### D7. The meaning of 61 doubts is spread over the enum, four EnumSets and two resolvers

**Low**, new on the PR.

Cause: SigDoubt, SigAnswerComposer

Repair: One table

Second check: confirmed in part. The counts are right, the harm is small.

Repeated by me: no.

### D18. The title calls the package "clean-room"; it was not made that way

**Low**, new on the PR.

Examples (PR | release (right)):

- code lines of 20 or more characters that stand word for word in the old RxUtil: first version 794 of 2,556 (31 %), last version before the rewrite 751 of 3,489 (22 %), now 24 of 9,879 (0.2 %)

Cause: the title of the pull request; no file of the package uses the word

Repair: Take the word out of the title: the code is new, the method was not a clean room

Repeated by me: yes.


## Comments of the other reviewers

163 points were checked against the head commit; some were raised more than once. They come from 46 inline threads, the longer reviews of 16 to 23 December, the design review of the first parser, the scanners, and the five-checkpoint plan of 23 December.

| Source | Points | Fixed | Code gone | Accepted or no defect | Open | Came back |
| --- | --- | --- | --- | --- | --- | --- |
| CodeRabbit | 28 | 22 | 0 | 2 | 2 | 2 |
| Codex | 1 | 1 | 0 | 0 | 0 | 0 |
| Security scanners (CodeQL, SpotBugs) and SonarCloud | 10 | 0 | 1 | 7 | 2 | 0 |
| yingbull, 23 December, request for changes | 15 | 0 | 0 | 1 | 14 | 0 |
| yingbull, all other reviews and replies | 64 | 34 | 11 | 2 | 17 | 0 |

The five-checkpoint plan has 45 more points: 1 is done, 5 are right, 8 are right in part, 9 are wrong, and 22 are not done on the pull request ("open" in the table below). Of these 22, 6 are right, 15 right in part and 1 wrong; what I take over from them stands in the plan below.

**What I confirm**

- *The request for changes of 23 December is right in every example.* All seven reproduce. This review found two more of the same kind: `Take 1 tab at 0, 2 and 6 weeks, then every 8 weeks` gives 3 and `Give dose #2 today` gives 2; both should be none. Its three design changes point the right way: read the product once, keep the schedule until the doses are counted, check the total. They do not cover the largest group of errors, words that change the count and are dropped or misread. A fourth rule is needed: every phrase is used, belongs to a named remark, or takes the number away. On the pull request 8 of its 14 tests fail; with the joined repairs all 14 pass.
- *Two CodeRabbit findings came back when the reader was rewritten on 23 December.* The exact examples work, the other half of each comment does not: `Take 1 tab daily for 7 days then stop! 2 tabs daily for 3 days` gives 7 (13), and `Take 1 tab qam, do not crush, 2 tabs qhs x 30 days` gives 30 (90). The tests named in the replies are gone. With the joined repairs all 11 variants are right or withheld.
- *One SpotBugs case-folding alert is a real defect* (`SigPhraseParser.java:182`): a French word with a typographic apostrophe counts as read. The other eight open alerts of that kind are harmless, but one of them (`SiteParser.java:356`) stands on lines with another error: `BE CAREFUL` in capitals is read as both eyes (P14).
- *The Sonar finding on `RxUtil.java` (line 847 on the analysed commit, 854 on the head) is a false alarm:* empty directions give no error. It still fails the quality gate, and reading the getter once should clear it. Sonar has not analysed the head commit.
- *A dose in brackets after a tube size is still multiplied.* `Apply 15 g (2 pumps BID) x 7 days` gives 210, `Apply 10 g (1 pump BID) x 7 days` 140, `Apply 30 g (3 pumps BID) x 7 days` 420. Only the example with one pump of 30 g is withheld, because it is above a limit of 10 g for one pump (`ProductDoseResolver.java:52`). The scoop example of the same comment, `Take 30 g (1 scoop BID) x 7 days`, also gives 420, but the answer key takes this as right (`Take 30 g (1 scoop daily) x 7 days` is 210 there), because a scoop can hold 30 g. The people who sign should confirm it. None of the tried repairs covers this; it belongs to P9.
- *The custom note is fixed on the card only.* The save still refuses it with HTTP 500, as on the release (S23).

**Where I disagree**

- *The five-checkpoint plan* merges the answer key early (its step 1.4), as I do. But it leaves the blind rounds and the signatures to the last checkpoint, and it does not name the seven wrong answers that were posted 51 minutes earlier on the same commit.
- *Its typed reply for the card has no `route`.* The page checks that field (`SearchDrug3.jsp:3319-3327`) and would refuse every reply.
- *A `@Transactional` save service would lose the handling of a failed commit,* which `RxSaveReceiptCommitIntegrationTest` pins.
- *Seven flags in a state object of their own cut one state in two.* The values and the marks belong together.
- *A strict content security policy on SearchDrug3.jsp would stop three included pages* (ListDrugs, LimitedUseCode, RenalDosing).
- *It does not mention the second calculator in WriteScript.jsp.*
- *The H2 job is not slow because of this work.* It stalls on the release branch too (3 of 36 runs there, 3 of 34 here), inside the CDS export tests.
- *`AsciiCase` and the 387 maintainability findings* change no answer; entries in the SpotBugs filter and limits for new code are enough. *The 538 empty coverage floors* are the same on the release branch. *The conversion of whole pages and actions* is outside the part that is replaced.

**Still open around the comments**

- GitHub shows eleven threads as open. Seven are the SpotBugs alerts. The other four are fixed and can be resolved: two about `quantitySuggestionSites`, one about a taper with a daily maximum, one about the unread `ProductContext.quantity`. No test on the head holds the first three repairs.
- *No review bot has read the present reader.* CodeRabbit and Codex saw the commit of 15 December (`3f12b23f2e`); the reader was replaced on 23 December (`654898148b`). On the head CodeRabbit, Sourcery and cubic did not review, and GitGuardian did not scan for secrets because the pull request is too large.
- *Two entries of the tracker #7483 of 24 December touch this part:* P2-405 (an empty stored default quantity) and P2-407 (the shared default quantity, S21). A third, P1-98, makes missing lengths worse: long-term drugs without a length drop out of the consultation import.

| Source | Comment | State on the PR head |
| --- | --- | --- |
| yingbull (five-checkpoint plan) | Step 1.4: cherry-pick the 6 commits of the Step 4 branch (14 key files, recorded answers, licences) and reconcile the rows affected by 8dcc5dd73f. | open |
| yingbull (five-checkpoint plan) | Step 1.1: tapers and parallel steps are already checked against a trailing daily ceiling; only regression tests are missing. | open |
| yingbull (five-checkpoint plan) | Four outdated review threads (quantitySuggestionSites, ProductContext.quantity, taper ceiling) are still to be verified and resolved. | done |
| yingbull (five-checkpoint plan) | Seven IMPROPER_UNICODE alerts are open. Six sites need ASCII folding; SigPhraseParser:182 compares French text and must not be folded as ASCII. | open |
| yingbull (five-checkpoint plan) | The Sonar gate fails with a C reliability rating because of a null-pointer blocker in RxUtil.java:837-847. | open |
| yingbull (five-checkpoint plan) | 387 maintainability findings are blockers to clear, by reworking six large parser classes. | right in part |
| yingbull (five-checkpoint plan) | The H2 job hit a 65-minute timeout, and the prescription tests must be profiled and made faster. | open |
| yingbull (five-checkpoint plan) | Nine coverage-floor files of the first parser version are still committed. | open |
| yingbull (five-checkpoint plan) | Floors are missing for about 70 new grammar classes and RxCardQuantityResolver. | open |
| yingbull (five-checkpoint plan) | The evidence job failed with 538 unreviewed zero floors, and the goal is 0. | wrong |
| yingbull (five-checkpoint plan) | The parser guide and CLAUDE.md name tests and scripts that do not exist, and the behaviour-changes page is a placeholder. | open |
| yingbull (five-checkpoint plan) | Size of the PR: 177 files, +37,428/-4,134, 77 parser files with 24,087 lines, action +163/-66, RxPrescriptionData +150/-3, Step 4 branch 6 ahead and 1 behind. | right |
| yingbull (five-checkpoint plan) | The parser is pure JDK without regular expressions, in 7 layers without a cycle, with 8 public types and RxUtil as its only caller, and a test enforces it. | right |
| yingbull (five-checkpoint plan) | SigParserGuideUnitTest runs more than 100 examples of the guide and checks every reason, doubt and layer entry. | right |
| yingbull (five-checkpoint plan) | RxWriteScript2Action is a 3,945-line plain Struts action with servlet fields, a static DAO and about 20 SpringUtils lookups, and this PR added recalculation logic to it. | open |
| yingbull (five-checkpoint plan) | Checkpoint 3 converts 'all 10 entry-point classes' and calls its table of actions forwarding to the three pages exhaustive. | right in part |
| yingbull (five-checkpoint plan) | Scriptlets, script blocks and inline handlers per page: prescribe.jsp 229/6/46, WriteScript.jsp 178/14/47, SearchDrug3.jsp 139/25/40; the PR adds about 70 lines of inline script. | open |
| yingbull (five-checkpoint plan) | The PR puts seven mutable editor flags into RxPrescriptionData.Prescription, mixing page state with the stored record. | open |
| yingbull (five-checkpoint plan) | 24 Node tests read the page source and must be updated when the scripts move to js/rx/. | right in part |
| yingbull (five-checkpoint plan) | 11 Java regression tests assert on the text of these pages. | right |
| yingbull (five-checkpoint plan) | There are 5 RxWriteScript2Action* suites. Gate 2 is these suites plus RxCorrectionSaveRollbackIntegrationTest. | wrong |
| yingbull (five-checkpoint plan) | The final check runs 'all 13 Rx Playwright suites' with no page error and no CSP violation. | wrong |
| yingbull (five-checkpoint plan) | The prescribing pages and actions this PR touches are to be migrated to the MVC standard in this PR, as 'authorized scope'. | wrong |
| yingbull (five-checkpoint plan) | The new class names follow layer-names.md. | right in part |
| yingbull (five-checkpoint plan) | RxCardQuantityResolver is a licence outlier. All new Java, JS and JSPF files use AGPL-3.0-or-later, as relicense_gpl3_headers.py shows. | wrong |
| yingbull (five-checkpoint plan) | RxCardQuantityResolver is a static class with a *Resolver name that both changes the card (settle) and reads the request for a translated notice (notice). | open |
| yingbull (five-checkpoint plan) | Extract the seven flags into pageUtil.RxStagedCardState (Cloneable, Serializable for the session), held by Prescription, with thin compatibility delegates. | open |
| yingbull (five-checkpoint plan) | RxStagedCardCalculationService takes over the calculation methods of the action. | open |
| yingbull (five-checkpoint plan) | RxUtil stays the only caller of the parser, and the new service calls RxUtil. | open |
| yingbull (five-checkpoint plan) | RxStagedDraftValidator is a pure validation service with matchesCardName, matchesProductCalculation, legacyNeedsProductReview, validCustomName and the dose and eye checks. | open |
| yingbull (five-checkpoint plan) | Replace the untyped map of calculationResult with a record that has the 'exact JSON wire property names' in the plan's list. | open |
| yingbull (five-checkpoint plan) | Move updateSaveAllDrugsLocked, saveDrug and updateLongTermStatus into a @Transactional RxPrescriptionSaveService, replacing the manual transaction manager. | wrong |
| yingbull (five-checkpoint plan) | Turn the prescribing actions into Spring prototype beans with constructor injection and keep compatibility constructors for the tests. | right in part |
| yingbull (five-checkpoint plan) | One view-model assembler per page: RxPrescribeCard, RxWriteScript and RxSearchDrug. | right, but outside this part |
| yingbull (five-checkpoint plan) | Send `script-src 'self'; script-src-attr 'none'` on WriteScript.jsp and SearchDrug3.jsp once their own scripts are moved out. | wrong |
| yingbull (five-checkpoint plan) | Setting `carlosLinkedScripts` makes LogoutBroadcastFilter emit a linked script with an integrity value. | wrong |
| yingbull (five-checkpoint plan) | Leave the shared header and sidebar files untouched because three unmigrated pages include them, and create new rxHeader and rxSidebar fragments. | right in part |
| yingbull (five-checkpoint plan) | Bring the three pages from 154, 39 and 32 raw scriptlet outputs to 0. | right in part |
| yingbull (five-checkpoint plan) | Gates 3 and 4 (existing Java and Node tests, jspc, encoder lint) are enough to convert actions and pages without regressions. | wrong |
| yingbull (five-checkpoint plan) | Checkpoint 5 finishes with two clean blind rounds and the clinician's ledger, after the web work. | open |
| yingbull (five-checkpoint plan) | Five checkpoints in one PR: parser clean-up, state and services, all actions, all pages, then coverage and verification. | open |
| yingbull (five-checkpoint plan) | The web migration can be part of this PR, modelled on Master Record and DHDR. | right in part |
| yingbull (21 December) | With a dose in brackets, the tube or pack size in front of it is multiplied as the dose (`Apply 30 g (1 pump BID) x 7 days` gives 420). The comment says the release withheld all such rows. | open |
| yingbull (21 December) | A malformed or improper mixed fraction inside the bracket (`1 1/0`, `1 0/2`, `1 3/2`) is accepted and gives 14 or 35. | fixed |
| yingbull (21 December) | RxUtil.quantitySuggestionSites and eyeDirectionClarification parse with the drug form only and can disagree with instrucParser, which uses the whole product. | fixed |
| yingbull (21 December) | Ledger defect N14: `Take 1/2 international units O.S. once a week for 2/52` on a 500 mg tablet saves a dose of 1; an amount that cannot be converted must not become one unit. | fixed |
| yingbull (21 December) | The parser is a hybrid: a 965-line lexer of 15 kinds in front of 136 regular expressions that read the text again. | code gone |
| yingbull (21 December) | Legacy contortions: 5-boolean LexContext, two views of the text, taper context spliced into prose, OU/OS decided in the lexer but OD in patterns. | code gone |
| yingbull (21 December) | A daily limit written after a taper is not checked against the earlier steps: `Take 2 tabs QID x 3 days then 1 tab QID x 3 days. Max 4 tabs daily.` gives 36. | fixed |
| yingbull (21 December) | Open defects N04 (eye taper with a held step), N12 (taper with a step in units), and the on/off cycle of a course is lost on the prescription. | fixed |
| yingbull (21 December) | Span-tracking members (DoseResult.spans, DurationResult.span, DailyLimit.span, IntermittentCourse.span, SigDocument.tokens) have no production user. | code gone |
| yingbull (21 December) | Dead code (ProductContext.quantity, existingRoute, hasMultipleDosingSteps) and an orphaned coverage floor SigClause.java.json. | open |
| yingbull (21 December) | Character helpers are duplicated across files and four definitions of white space coexist. | code gone |
| yingbull (21 December) | 21 equalsIgnoreCase calls cause 26 IMPROPER_UNICODE notices; Sonar lists 146 open issues; 9 methods are longer than 50 lines, up to 145. | open |
| yingbull (21 December) | SigArchitectureUnitTest pins 4-space indentation, private method names and exact call counts. | fixed |
| yingbull (21 December) | Target design: bounded text, one lexer, a grammar over tokens, one semantic resolver with a safety gate that accounts for every number, exact arithmetic, one result for all callers. | open |
| yingbull (21 December) | Plan: Phase 0 before merge, Phases 1 to 3 as later pull requests, Phase 4 structured storage and entry of directions. | open |
| yingbull (22 December, about both parsers) | Regression: with a dose in brackets, the amount before the bracket is saved as the dose (six rows; in a grid of 29,952 directions 6,656 rows on v1). | open |
| yingbull (22 December, about both parsers) | Regression: a malformed fraction inside the brackets is accepted although the same text outside is refused. | fixed |
| yingbull (22 December, about both parsers) | The ledger explains the pinned sample, not the parser: with two other seeds 119 changed answers had no rule. Run the comparison in CI with an unused seed. | open |
| yingbull (22 December, about both parsers) | Seven example directions from other seeds whose changed answers no ledger rule explained, some of them doubtful. | fixed |
| yingbull (22 December, about both parsers) | The facade's form-only parses disagree with the full parse on 33 of 40,388 inputs, without changing a suggested quantity; it does not block the merge. | fixed |
| yingbull (22 December, about both parsers) | Five behaviours exist on the release too, so they are owner decisions and not regressions (amount without a matching strength = one unit; taper over its limit; `Apply 30 g. 1 pump BID`). | accepted |
| yingbull (22 December, about both parsers) | Readers do not use the lexer, its answers are passed by editing the text, taper steps are parsed from built strings, 147 patterns. | code gone |
| yingbull (22 December, about both parsers) | Keep the boundary rules of SigArchitectureUnitTest, drop the maps that pin private method names and call counts. | fixed |
| yingbull (22 December, about both parsers) | A change of +65,606 lines on a release line in stabilisation is a scope decision; the alternative is develop plus a small fix for #7223. | accepted |
| yingbull (22 December, about both parsers) | Suggested order: 1 bracket fixes with tests, 2 scope, 3 ledger in CI with a second seed, 4 strength in the facade, 5 one-unit rule, 6 design. | open |
| yingbull (22 December, about both parsers) | A 60,025-character input that is mostly one run of white space takes 441 ms on the release and 38 ms on the PR. | fixed |
| yingbull (22 December, about CI) | The red H2, CDS export, Node, Evidence and installed-export checks were failures of the release branch itself (five named tests, a bound of 4,096 statement shapes), repaired by #7462. | fixed |
| yingbull (22 December, about CI) | Properties Key Parity fails on keys the release tip is already missing, not on the PR's eight new WriteScript keys. | fixed |
| yingbull (22 December, about CI) | RxWriteScript2ActionIntegrationTest failed 19 rows because a staged card without a calculated quantity now keeps an empty quantity; bcadd18507 corrects the expectation. | fixed |
| yingbull (22 December, about CI) | The coverage floors are this PR's own item: sources changed without a new floor, new classes without one. | open |
| yingbull (22 December, about CI) | Four threads are open with measurements: the form-only context (two), the taper with a daily limit, and the unread ProductContext.quantity. | fixed |
| yingbull (22 December, about CI) | The branch conflicts with the release in six files, and three release behaviours must be carried into the new package. | fixed |
| yingbull (22 December, about CI) | To carry over: `disp.`, `qty.`, `mitte`, `quantity`, a colon after the word, `N total`, repeats in brackets. | fixed |
| yingbull (22 December, about CI) | To carry over: a closing drop count of an eye taper is the total of the whole course, and the taper is refused when it disagrees. | fixed |
| yingbull (22 December, about CI) | To carry over in DispenseCalculator: a blank frequency gives zero, padded codes are stripped, Q1H to Q12H counts round up. | fixed |
| yingbull (17 December) | The H2 job was killed at its 60-minute limit after the forks stopped writing; no test failed and the PR did not cause it. | open |
| yingbull (16 December) | No change for the frequency of on/off courses: the base already stores the daily rate without the cycle, and there is no place to store the cycle; `every other week x 5 weeks` gets no frequency and no quantity. | fixed |
| yingbull (16 December) | The remaining IMPROPER_UNICODE notices are in the JDK-only package; annotating them would add an import, so maintainers must choose between annotation and exclude filter. | open |
| yingbull (16 December) | Sonar's one blocker (S6418 on a constant's name) is cleared by a rename; floors for the 13 new sources are bound; the branch has no conflicts. | code gone |
| yingbull (17 December) | A custom note that states a dispense count now gets a policy violation that blocks saving; the base did not do this. | the card is fixed; the save still refuses it, as on the release (S23) |
| yingbull (17 December) | Counselling sentences are read as dose holds or extra doses, so route, frequency and quantity are dropped. | fixed |
| yingbull (17 December) | A course followed by the word `on` is taken for an on/off cycle; frequency and quantity are dropped. | fixed |
| yingbull (17 December) | `Inject N units` fills the quantity with the total units; needs a clinical decision. | fixed |
| yingbull (17 December) | The PR description says callers see zero breaking changes, but four behaviours differ from the base. | code gone |
| yingbull (18 December) | Blocking: `Apply 30 g (1 pump BID) x 7 days` on a 1% cream gives 420 instead of withholding. | open |
| yingbull (18 December) | Blocking: malformed mixed fractions are accepted inside a bracket that restates the strength. | fixed |
| yingbull (18 December) | Blocking: quantitySuggestionSites disagrees with the parse because it drops the strength and skips the normalising of fractions. | fixed |
| yingbull (18 December) | Follow-up: a taper with a daily limit at the end is not checked (existed before the PR). | fixed |
| yingbull (18 December) | Follow-up: unused members SigParser.lexer, resolveFinalRoute's existingRoute, ProductContext.quantity. | code gone |
| coderabbitai[bot] | UniqueMedicationList uses the frequency as the regimen key and leaves out the written text when it is not blank, so a course with weeks off and a continuous one collapse into one row. | fixed |
| coderabbitai[bot] | The CDS export publishes the same field as the standard Frequency, so an alternate-week course can be exported as plain BID. | fixed |
| yingbull (23 December) | Design change 1: resolve product information once; make concentrations comparable, keep the written ratio through parsing, refuse zero amounts, and do not let the label's volume decide which ingredient was meant. | open |
| yingbull (23 December) | Design change 2: keep the schedule (on/off weeks, hourly interval) until the administrations have been counted; do not average it into a daily or weekly rate. | open |
| yingbull (23 December) | Design change 3: validate every proposed quantity; check that a whole dose fits the limit and that the total can be reached; keep the decision in the parser. | open |
| yingbull (23 December) | The same combination liquid gives 70 or 14 for `Take 40 mg twice daily for 7 days`, depending on how the label writes it. | open |
| yingbull (23 December) | `Take 250 mg of 125 mg/5 mL BID for 7 days` with a selected 250 mg/5 mL suspension gives 70 without a warning. | open |
| yingbull (23 December) | `Take 2 tabs as needed, max 1 tab per day, for 7 days` gives 7 although one dose is above the limit. | open |
| yingbull (23 December) | `Instill 1 drop in each eye twice weekly on alternate weeks for 3 weeks` gives 6 drops instead of 8. | open |
| yingbull (23 December) | `Take 2 tabs every 24 hours for 1.5 days` gives 3 instead of 4. | open |
| yingbull (23 December) | With only the custom name `Example 250 mg/5 mL suspension`, `Take 1 daily x 7 days` gives 7 although the unit is unknown. | open |
| yingbull (23 December) | The custom name `Example 0 mg/5 mL suspension` with `Take 5 mg daily x 7 days` throws IllegalArgumentException. | open |
| yingbull (23 December) | 1,625 existing checks pass; the added class SigQuantityReviewUnitTest gives 8 failures and 6 passes. | open |
| yingbull (23 December) | Before the merge verify on the card that a withheld suggestion clears an earlier calculated value, keeps a typed quantity and shows the reason. | open |
| yingbull (23 December) | Add the cases to the clinical review ledger. | open |
| yingbull (23 December) | Complete the planned clinical sign-off before the merge. | open |
| yingbull (23 December) | Keep the JDK-only parser, the single entry through RxUtil, exact arithmetic and explicit reasons. | no defect |
| github-advanced-security[bot] (SpotBugs + Find Security Bugs) | DispenseCalculator.java:51 handles a Unicode case mapping improperly: `switch (Objects.toString(durationUnit, "").strip().toUpperCase(Locale.ROOT)) { case "D" -> 1; case "W" -> 7; case "M" -> 30; default -> 0; }`. | no defect |
| github-advanced-security[bot] (SpotBugs + Find Security Bugs) | RouteResolver.java:84 handles a Unicode case mapping improperly: `reading.routes().stream().anyMatch(route -> route.equalsIgnoreCase(code))`. | no defect |
| github-advanced-security[bot] (SpotBugs + Find Security Bugs) | RouteResolver.java:105 handles a Unicode case mapping improperly: `return text.equalsIgnoreCase(code) ? text : code.toUpperCase(Locale.ROOT);`. | no defect |
| github-advanced-security[bot] (SpotBugs + Find Security Bugs) | ScheduleParser.java:211 handles a Unicode case mapping improperly: `abbreviation && typed.equalsIgnoreCase(schedule.code()) ? schedule.named(typed) : schedule`. | no defect |
| github-advanced-security[bot] (SpotBugs + Find Security Bugs) | SiteParser.java:356 handles a Unicode case mapping improperly: `token.text().equals(token.text().toUpperCase(Locale.ROOT))` for re, le and be. | no defect |
| github-advanced-security[bot] (SpotBugs + Find Security Bugs) | SiteParser.java:367 handles a Unicode case mapping improperly: `boolean capitals = token.text().equals(token.text().toUpperCase(Locale.ROOT))` for ad and as. | no defect |
| github-advanced-security[bot] (SpotBugs + Find Security Bugs) | SigPhraseParser.java:182 handles a Unicode case mapping improperly: `boolean translated = !word.equalsIgnoreCase(scan.tokens.at(i).text());`. | open |
| yingbull (plan of 23 December) | There are 7 unresolved IMPROPER_UNICODE alerts, all in prescript.sig; fixing those 7 brings SpotBugs to 0. | open |
| yingbull (plan of 23 December) | Fix six of the alerts with a new package-private AsciiCase class in prescript.sig, audit five more sites, and do not use ASCII folding at SigPhraseParser:182. | open |
| sonarqubecloud[bot] | Quality Gate failed: C Reliability Rating on New Code (required B or better). | open |
| sonarqubecloud[bot] | javabugs:S2259: `written.trim()` in RxUtil.instrucParser will throw a NullPointerException (line 847 at 6f70cbc898, line 854 on head). | no defect |
| yingbull (commit message) | Commit 00e6f41a61 'clear the reliability findings in the directions parser' cleared the Sonar reliability findings. | open |
| yingbull (plan of 23 December), quoting SonarCloud | There are 387 unresolved maintainability findings to fix, such as a dangling Javadoc, nested ternaries and high cognitive complexity. | open |
| github-advanced-security[bot] | Review 6361873870 (15 December, commit 3f12b23f2e): SpotBugs + Find Security Bugs found more than 20 potential problems. Reviews 6472804148 and 6473651515 carry seven single comments about upper and lower case. | code gone |
| yingbull (16 December) | The REDOS and IMPROPER_UNICODE notices in RxUtil are annotated; the rest, in prescript.sig, need either the annotation import or the filter under .github/ and are left for a maintainer decision. The Sonar blocker S6418 is cleared by a rename. | open |
| yingbull (design review of the first version) | 21 equalsIgnoreCase calls cause 26 notices and are easily replaced with a SigScan.equalsAsciiIgnoreCase helper; Sonar reports 146 open issues. | code gone |
| chatgpt-codex-connector[bot] | Upper-case `OU`, or a written number before `ou`, made an oral direction ophthalmic: `Take 1 OU 2 tabs PO daily x 10 days` and `Take one ou 2 tabs PO daily x 10 days` got route OU and a doubled site count. | fixed |
| coderabbitai[bot] | `RxUtil.wholeDurationUnits(0.9999996, 1, "OD", "D")` returns "1" although the quantity does not cover a day; it should floor the exact ratio. | no defect |
| coderabbitai[bot] | `Take 1 1/0 tablet PO BID x 7 days` was read as one tablet and gave quantity 14, instead of rejecting the invalid fraction. | fixed |
| coderabbitai[bot] | A range with spaces around the hyphen loses its lower bound: `Take 2 - 4 daily x 7 days` gives a dose of 4 to 4. | fixed |
| coderabbitai[bot] | `ExactAmount.parse("-2147483649").ceilingUnits()` returns 2147483647, because the negative value is not bounded before it is narrowed to an int. | fixed |
| coderabbitai[bot] | A later drop total that contradicts the per-eye allocation was accepted: `Instill 2 drops total, 1 drop each eye, 3 drops total BID x 7 days` gave 28. The follow-up asked for the same check for a trailing `1 drop total`. | fixed |
| coderabbitai[bot] | The JavaDoc of `ParsedSig.suggestedQuantity` said an uncalculated quantity is `null`, while refused and conflicting directions returned 0; both values should be documented. | fixed |
| coderabbitai[bot] | A product strength written `1000 international units` was not recognised, so 2000 IU came to one tablet instead of two. | fixed |
| coderabbitai[bot] | A strength range written high to low (`Take 500–250 mg BID for 7 days` of a 250 mg tablet) was silently swapped to 1-2 tablets with no reversed-range warning. | fixed |
| coderabbitai[bot] | With no product strength, a strength range gave a fractional capsule count: `100-150 mg` of a CAPSULE came to 1 to 1.5 capsules. | fixed |
| coderabbitai[bot] | `Take 10 mg (1 tablet PO BID) x 7 days` lost its frequency, dose and quantity, because the outer 10 was taken for a supply count. | fixed |
| coderabbitai[bot] | In `Take 1 tab b.i.d. for 7 days` the clause splitter took the last dot of `b.i.d.` for a sentence end and put `for 7 days` into a separate counselling clause, so the length would be lost. | fixed |
| coderabbitai[bot] | `Take 1 tab daily for 7 days then stop!` counts `stop!` as a second dosing step. More end punctuation should be stripped, but a closing part that holds another dosing instruction must still be rejected. | came back |
| coderabbitai[bot] | `Do not chew or split the dose in half` becomes an active dose change. One negation should cover the listed verbs, but not a separate instruction such as `Do not chew; split the dose in half`. | came back |
| coderabbitai[bot] | When many measurement ranges share one conditional clause, each one rescans the clause from its start, so time grows with the square of the length. | fixed |
| coderabbitai[bot] | The lexer's lookup of dotted abbreviations reads a whole run of dotted words again from every word, which is quadratic work. | fixed |
| coderabbitai[bot] | In `Prendre .25 ou .5 comprimé` the French `ou` (or) is read as the eye site OU, because only whole numbers were recognised on both sides. | fixed |
| coderabbitai[bot] | When a quantity unit such as `bottle` is recorded, the parser has no calculated count, so a correct `(40 drops)` is reported as inconsistent. | fixed |
| coderabbitai[bot] | In `INR = 3 BID` the threshold 3 is read as the dose, because `=` was not treated as a comparison. | fixed |
| coderabbitai[bot] | The lexer's time test should include a long dotted run that is no known abbreviation, because the spaced text never exercised the slow lookup. | open |
| coderabbitai[bot] | A test named as proof of linear scaling only checks a fixed time limit, so the name claims more than it shows. | open |
| coderabbitai[bot] | The test on stripping dispensing footers passes when only one of the two results is stripped; it should check both. | fixed |
| coderabbitai[bot] | An as-needed (PRN) course with a length should give no quantity, because the real use is unknown. The author declined and the bot withdrew. | accepted |
| coderabbitai[bot] | The public parser methods of RxUtil need written contracts, above all the difference between 0 dispensing sites and a `null` clarification. | fixed |
| coderabbitai[bot] | With 70 spaces between `for` and `BP`, `Take 1 tablet for<70 spaces>BP twice daily for 7 days` loses its frequency, because v1 only looked back 64 characters and took the clause for BP monitoring. `Check BP twice daily` must stay monitoring. | fixed |
| coderabbitai[bot] | The blank-form test only sets `brandName`, so `card.isCustom()` is false and the test can pass even if the custom-drug path is broken. Set `customName`, clear `brandName` and assert `isCustom()`. | fixed |
| coderabbitai[bot] | The log-privacy test uses `allSatisfy`, which also passes when a catch block logs nothing. Each `isRxUniqueInStash` call should be shown to log exactly one message. | fixed |
| yingbull | A custom note that states a dispense count (`Take 1 tab daily x 30 days. Dispense 60 tablets`) got a policy violation that blocks the card, although a custom note has no quantity field to correct. | fixed on the card; the save still refuses it, as on the release (S23) |
| yingbull | Counselling such as `Hold tablet under the tongue until dissolved`, `Take an extra glass of water` or `If you miss a dose, skip it` was read as a hold or an extra dose, so route, frequency and quantity were lost, and for eye drops the save was refused. | fixed |
| yingbull | A course followed by the word `on` (`x 7 days on an empty stomach`, `for 2 weeks on waking`) was taken for an on/off cycle, so frequency and quantity were lost, or the save was refused. | fixed |
| yingbull | `Inject N units` fills the quantity with the total number of units (`Inject 12 units QHS x 30 days` gave 360 where the release gave none). The number has no unit and can be read as 360 mL. | fixed |
| yingbull | In `Apply 30 g (1 pump BID) x 7 days` the 30 g is the size of the tube, but it was taken for the dose, which gave 420. The same for thin layer, FTU, application, and `Take 30 g (1 scoop BID)` on a powder. | open in part: `Apply 30 g (3 pumps BID) x 7 days` 420. The scoop example of the same comment, `Take 30 g (1 scoop BID) x 7 days`, also gives 420, but the answer key takes this as right (`Take 30 g (1 scoop daily) x 7 days` is 210 there), because a scoop can hold 30 g. The people who sign should confirm it |
| yingbull | Malformed fractions inside the bracket were accepted: `(1 1/0 tablet PO BID)` and `(1 0/2 ...)` gave 14 and `(1 3/2 ...)` gave 35. | fixed |
| yingbull | `quantitySuggestionSites` disagreed with `parse`: it passed only the drug form, not the strength, and did not normalise written fractions. So `Take 10 mg (2 tablets PO BID)` on a 10 mg tablet was withheld by the parse but reported 1 site. | fixed |
| yingbull | Goes with the comment in the row above: `RxUtil` should pass `productContextOf(rx)` and not only `rx.getDrugForm()`, so that the sites answer sees the same strength and unit as `instrucParser`. | fixed |
| yingbull | A daily maximum at the end of a taper was not checked against the earlier steps: `Take 2 tabs QID x 3 days then 1 tab QID x 3 days. Max 4 tabs daily.` gave 36 although step 1 is 8 a day. The reviewer said the release did the same. | fixed |
| yingbull | The field `lexer` of `SigParser` is assigned in the constructor and never read. | code gone |
| yingbull | The parameter `existingRoute` of `resolveFinalRoute` is never read. | code gone |
| yingbull | `ProductContext.quantity` is filled by `RxUtil` and documented as `used to infer duration when omitted`, but nothing reads it. | fixed |

## The plan

**Scope.** The part of prescribing that reads directions, works out quantity and length, keeps these values on the card, checks them at the save and shows them. It is replaced entirely, on `release/2026.08`. The rest of the card is touched only where this part meets it. At the end no old code of this part is left on the card, in the save or in `RxUtil`, and no bridge. Beside it stay: the check for unsafe abbreviations (`RxInstructionPolicy`), the checks of dose, length and quantity in the favourites editor, the tables for frequency and length in the CDS exports, and one end date, for imported drugs that are renewed through the REST service (`RxWebService.java:724-747`). That end date counts a month as a calendar month, the card counts 30 days.

**Verdict on the design of #7327.** The reader is worth keeping: a second, smaller reader built as a trial was worse. What has to change is around it and in its rules. Words are dropped in silence, averages are used where days should be counted, and the card stores results that go stale.

### What is there at the end

| Piece | What it guarantees, and by which construction |
| --- | --- |
| **Reader**, package `prescript.sig` | A rule cannot drop words without saying so. It returns a phrase, a remark of a named kind, or a doubt. A doubt means no quantity. What was set aside is listed for the card |
| **Counter**, `Timetable`, with one class for the frequency | It counts the days that have a dose. There is no average left to be wrong. Quantity, daily maximum, length and end date use the same count |
| **Product**, one record | Form and strength are read once: known, absent or unreadable. Every strength in the directions is compared with it |
| **Card value**, `StagedSig` (immutable), with `StagedSigCalculator` | It holds only what was put on the card: the words, what a person typed, the stored row, the product. Everything shown is worked out from it each time, so nothing can be stale, and the save stores exactly what was shown |
| **Page script**, `src/main/webapp/js/rx-sig-card.js` | It sends edits and draws the answer. It calculates nothing |

### Keep, rework, delete

Lines are code lines, except where "all" is written.

| Piece | Lines | Verdict |
| --- | --- | --- |
| Text, tokens, phrases, exact fractions, doubts, reasons in five languages, the notice that never blocks | most of 14,838 | keep |
| Rule loop, note rules, word lists for limits, ranges, pauses and extra doses | in it | rework: one list for each notion, every rule accounts for its words, leftover rules last |
| `Schedule`, `Course`, `CourseCalculator`, `MaximumDoseValidator` | in it | rework: count through `Timetable` |
| `DispenseCalculator`, a second arithmetic that uses averages | 81 | delete |
| `ProductContext`, `ProductStrength`, `ProductNames`, `ProductDoseResolver`, `CombinationDoseResolver` | in it | rework into one product step |
| `ParsedSig` | in it | rework: units, what was assumed, what was set aside |
| `RxCardQuantityResolver` | 52 | delete |
| `RxPrescriptionData.Prescription`: 32 fields, 78 methods | 344 | replace by one reference to `StagedSig`. 14 plain getters (dose, frequency, length, quantity, as needed, method, route, unit, text) stay, because seven classes outside prescribing read them, among them `Drug`, the CDS export, the fax PDF and the REST lookup |
| `RxWriteScript2Action`: 35 methods, parts of 12 more | 399, about 250 | delete |
| `RxUtil`: reading and arithmetic, the shared static default quantity | 347, 24 | delete, after four small functions that others use have a new home: `isBareQuantity`, `splitLeadingQuantityAndUnit`, `conflictingDispenseCount` and `isCountedForm` (callers: the footer, the favourites, `DrugStrength`). 39 functions for footers and renewals (582 lines) and 37 others (dates, creatinine clearance, card list, 381 lines) stay |
| Four guards for the order of requests | | reduce to one version for each card. It keeps the name `draftRevision`, because receipts, the save form and their tests use it |
| Script in `SearchDrug3.jsp` and `prescribe.jsp` | 730 and 166 | delete, one linked file of 250 to 300 lines (estimate) |
| Older full-page editor: `WriteScript.jsp`, `RxWriteScriptForm`, `RxChooseDrug2Action`; with them `updateSelectedCardLocked` of the save action (`RxWriteScript2Action.java:268-476`), `setStashIndex` of `RxStash2Action`, seven route results in `struts-prescription.xml` and the firewall rule 1107 | 2,120, 497, 180, 209 (all) | delete (decision 2) |
| The answer key, its written rules, the published directions | 8,657 answers, 45 rules, 29,705 texts | keep and merge, with licence records |
| The hand-written save transaction, receipts, routes, field names, refusal codes | | keep. The save gets one more check in step 2 |

### The order

Each step is one pull request into `release/2026.08` and works on its own. Each also renews three records that CI compares: the list of Node test cases (`docs/testing/release-2026.08-node-cases.json`), the CDS review (`docs/cds-spec-review.json`, with checksums of `RxUtil`, `RxPrescriptionData` and `RxWriteScript2Action`) and the coverage floors of changed and deleted classes.

**Beside the others: remove the older full-page editor** ("Step 3 Write the Prescription"). This ends S14 and the half of D16 about the later merge into `develop`. It can start now and should be merged before #7327, which changes 27 lines of the same page that would only be dropped later. It is a second page with its own calculator, and it rewrites doses: with a 10 mg drug, `20 mg BID x 10 days` becomes `2 mg BID for 10Days` and `Take 1 tab BID x 10 days` becomes `Take 1 MG  BID for 10Days` after one press of the button RD, on the release too. If it stays, 1,329 of its lines have to be rewritten and every step below serves two pages. The 11 links on six pages (favourites, allergies, View Medication and others) then open the prescribing card, and the part of `ChooseDrug.jsp` that works without `rx2` goes, because it posts to the deleted route. *Before the merge:*

- an own answer for a save that is not JSON (`RxWriteScript2Action.java:1790-1804` on the release, 1862-1876 on #7327);
- a browser run from all six pages and from the drug search window, each time with the right patient. A generic name in that window leads to the older editor today, because its links drop `rx2=true` (`ChooseDrug.jsp:208, 306, 404`);
- a new home for step 3 of the browser check `rx-medication-preservation`, and for `rx-favorites-choose-drug` and `gap-encounter-rx-add-favourite`, which use this way;
- a test that fails when anything still names the deleted parts;
- the tests that use this editor move to the save of the card. Three of them are tests that step 1 needs unchanged (`RxPatientWriteAuthorizationUnitTest`, `RxStashWriteIsolationUnitTest`, `RxSaveReceiptCommitIntegrationTest`).

After that #7327 conflicts in three files: the page, its Node test and `RxWriteScript2Action.java`. In each of them the lines for this editor are left out.

**Step 1. Repair #7327 and merge it as one squash commit.** Nearly all repairs need its reader, so splitting it would only move code twice. The people who write the blind set and the two who sign start on the first day (decision 1). Order inside, with the findings that each item ends:

1. *Proof first* (D4, D9 to D13, D15, D17, D19). The licence records are committed on `claude/bold-maxwell-c8xmzb`, on top of the answer-key commit `fb826259e9`. Merge that commit into #7327, before the next change of the reader. A trial merge has no conflict. The branch holds tests, directions, licences, one script and a change to `CLAUDE.md`, no production code. Its last commit says "Not for merging"; this plan replaces that. The tests are red at once: 253 of 8,657 answers differ, only 83 of them in the quantity, and 716 of the 29,705 recorded ones. So the first change makes the test compare values instead of the whole text. Then: the right answer and the accepted gap in two columns, the recorded answers written again, a table for each source with the answers that AI readers worked out for part of the published texts, and the directions of `gate-directions.tsv` in the test folder. New rows have the product as the card sends it, and the right length and end date (D4, D17): the gate file holds only the quantity. From then on every commit shows the answers it changes.
2. *Saved data* (S1 to S4, S7 to S9, S18 to S21, S23, S24, S26). First, directions on which the reader fails count as not read. The picked name is saved, and a name typed last no longer blocks the save. A written count (`#30`) gets a length, or the card says that it has none. Renewals keep their length, and with refills only when it covers them. Eye prescriptions can be renewed. The default quantity belongs to the request, not to a static field, and an empty stored default gets a meaning (decision 18).
3. *The reader* (D1, S10, S16 and every P finding that item 4 does not name). Every phrase is used, belongs to a named remark, or takes the number away; this also holds for sentences in front of the first dose. One list each for limits, ranges, pauses and extra doses. Then day ranges and points in time, places, steps, brackets, package words, French, and a reading time that no longer grows with the square of the length (P19).
4. *Product and counter* (P5, P6, P8, P10, P11, P46, P52, P53, P58, P62, D3, D7, D8). One product step. `Timetable` instead of averages, `DispenseCalculator` goes. One rule for the length. Exact volumes. One table says what each doubt means (D7). D3 ends only with steps 2 and 3, when the calculations of the action, the page and the older editor are gone.
5. *The card says it* (S5, S11, S12, S15, S17, S22, S25, D2). The words that were set aside, `at most 40` for as-needed doses, `directions come to 14` beside a typed number, and the questions that stop a save in all five languages (`SigClarification.java:35-50` and `RxInstructionPolicy.java:217-254` hold English only).
6. *Readers of the saved columns* (S6, and parts of S13 and S27; the rest of these two ends with the one card value of step 2). The reprint list shows `0 Qty` and the word `null` for a missing frequency or length (`RxPrescriptionData.java:2319, 2324, 2347-2348`). The medication list can show a drug twice when it is prescribed again through the drug search after the upgrade. Two chart boxes show a bare `Repeats:0` (`EctDisplayRx2Action.java:166`, `MedicationBlockLoader.java:112`). The CDS 5 export turns an exact `OD` into `QD`, because `OD` can be read as right eye, but passes `OD alternate weeks` and `OD-BID` on (`CdsExportMedicationMapper.java:155`). Two eForm tags leave out drugs with an empty frequency and print an empty dose as 0 (`apconfig.xml:1479-1497`).
7. *Housekeeping last* (D5, D6, D14, D18). Coverage records, a section "Sources" in the guide and the source names in `decisions.tsv`, a licence check in CI (a change in `.github`, which you apply), the Sonar line, the source of the 47 test lines, "clean-room" out of the title.

*What the tried repairs give.* `tried-repairs.patch` changes 53 files (+1,920 −355 lines) and applies to `8dcc5dd73f`. It covers most of item 2, about half of item 3, `Timetable` of item 4 and two notices of item 5, in English only. Take over single repairs, each with its tests, not the patch as a whole: it has no tests, and it adds 15 word lists where item 3 wants fewer. Not in it: the 70 further errors that stay wrong, a length or a notice for counted as-needed and weighed drugs, the one product step, exact volumes, the rule for an unknown strength (decision 5), a typed length without a unit (S24), item 6, and six repairs that were tried on their own (S5, S6, S10, S20, P42, P58).

*Merge when:*

- every error of this review gives the right number or none: the 133 directions that stand with the findings, 146 that were not on the list I repaired, 13 that came up among 312 fresh directions, and the 119 directions whose tests the pull request dropped;
- both day-by-day sets have 0 wrong (1,576 and 1,647 schedules; with the joined repairs 0 and 13, all 13 of the kind `1 tab and 2 tabs on alternate days`);
- no right number is lost without a reason: each one that goes blank stands on the signed list, with the rule that takes it (43 of the key and 1 of the everyday ones with the joined repairs);
- no sentence that changes the count leaves a wrong number, at any place (a number is still shown today in 274 of 1,500 texts, with the joined repairs in 137), and no harmless remark changes one (4 of 2,700 on both);
- no number contradicts one of the answers of the AI readers to the published texts until a person has decided the row;
- a new blind set passes: about 620 directions through the real save, also renewals, favourites, picked products and edits, worded by at least two people who have not seen the reader, judged on the saved dose, frequency, length, quantity and end date. The limit counts quantities: at most 1 wrong in 473 that are shown proves an error rate below 1 in 100 (95 %) for directions like those in the set. Every wrong dose, frequency, length or end date is repaired or signed. A reader that is truly at 1 in 473 still fails about one round in four;
- no drug ends on its first day without a warning. Counted as-needed and weighed drugs (`1 tab tid prn #45`, `Apply bid, 60 g`) do so today on the release, on the pull request and with the joined repairs;
- a prescriber and a pharmacist have signed the list of changed answers, grouped by rule, worst first, with methotrexate, opioids, warfarin, insulin and children's liquids apart;
- `RxSaveReceiptCommitIntegrationTest`, `RxConcurrencyIntegrationTest`, `RxStashWriteIsolationUnitTest`, `RxPatientWriteAuthorizationUnitTest`, `RxRestPrescriptionRollbackIntegrationTest`, `RxRePrescribe2ActionUnitTest` and `RxViewScript2ActionUnitTest` pass unchanged, one full run is green, and a trial merge into `develop` brings no new conflict outside `RxWriteScript2Action.java`. (The release branch alone already conflicts in more than 600 files.) If the older editor stays, a test holds its check for a changed product, because that merge can drop it without an error (D16).

The directions behind the first three gates, the 601 everyday ones and 299 fresh ones are in one file, `gate-directions.tsv`: 8,734 rows with the right answer and what the three versions give today. No clinician has checked these answers either.

*Say in the release notes:* the REST address `/rxlookup/parse` gives other answers for 48 % of the directions in the key; CARLOS itself never calls it. Going back to the older release leaves frequencies that it cannot read (534 of 7,284 rows).

**Step 2. One card value on the server.** `StagedSig`, `StagedSigCalculator`, one command for an edit, and the check inside the save itself, because `RxViewScript2Action.java:257` creates its own save action. Renewals, favourites and the REST address hand over the same value. From this step on the calculator calls the reader, not `RxUtil`; `SigArchitectureUnitTest`, which allows only `RxUtil`, changes with it. Routes and field names stay. The card fragment `prescribe.jsp` reads the new value from this step on, because it calls 6 of the methods that go (for example `getPolicyViolations` and `getTakeMinString`) and `RxCardQuantityResolver.notice`. Today's reply format and order numbers stay as a named bridge that step 3 removes.

*Why:* in a computer model of today's card (7 kinds of start, 5 directions, 17 kinds of edits; not real use) all 10,560,186 series of up to five edits were tried. 14.4 % end with a quantity that contradicts the directions (3.3 %) or a field, without a notice. The new value keeps these 13 rules:

1. A number shown as calculated follows from the words and values.
2. A default, recorded or calculated number that they contradict has a notice.
3. So has a typed number.
4. A field that differs from the words has a notice.
5. Every value shown is saved, and the saved words were read.
6. A card that shows the stored row saves that row.
7. An emptied number is stored as none.
8. A typed or recorded number is not replaced without a notice.
9. No number without directions.
10. Saved words and a number that was not typed agree.
11. A save is refused only when the card asks something.
12. Drawing the card again changes nothing.
13. The same card on the screen always saves the same.

*Before it starts:* 27 test classes call methods that go (637 calls, 282 of them in `RxWriteScript2ActionCardCorrectionUnitTest`), so they get one helper that builds a card. The 48 calls of internals in that class go through requests, and the helper names are agreed that the open pull request #7414 (questionnaires, on the same release branch) uses (D16). *Merge when:* the same series of edits keep the 13 rules with the real reader, as a unit test; an untouched renewal saves the same row; and the tests of saving, receipts and rollback pass, changed only where they set values of the card (`RxSaveReceiptCommitIntegrationTest.java:130, 182, 289, 365, 574-594, 604, 629` and `RxCorrectionSaveRollbackIntegrationTest.java:132, 198, 206, 413`).

**Step 3. One script on the page.** `rx-sig-card.js`, linked with its SHA-384 digest from `SearchDrug3.jsp` and not from the card fragment, because `carlos-ajax.js:488-523` runs only inline scripts of inserted HTML. The bridge, the old guards and the last functions of this part in `RxUtil` go. The notice moves next to the quantity field and is linked to it for screen readers. The Node tests that cut these functions out of the page (`rx-card-calculation-order.test.js`, `rx-card-input-handoff.test.js`) move to the new file. Four others cut the page at the same functions and are changed with them (`rx-stash-card`, `rx-favorite-handoff`, `rx-favorite-failure`, `rx-limited-use-code-persistence`). *Merge when:* the real reply of the server is fed to the page function, the browser checks run on the packaged application behind the firewall, and a test keeps code of this part out of `RxUtil` and the pages.

**Before the full release:** a larger blind round of about 1,900 directions with at most 1 wrong number, which proves 1 in 300. A reader that is truly at 1 in 473 fails it four times in five; to fail only one round in four it has to be at about 1 in 1,400; one place where clinics report wrong values; and a rule written down for when the reader is taken back.

**Only if #7327 misses the next beta:** a small pull request to today's release for the renewal length and the shared default quantity. Both errors are already with users.

### What each step ends

| Harm | On #7327 | On the release | Ends with |
| --- | --- | --- | --- |
| A picked generic is saved under another name (lorazepam as ATIVAN) | every pick from a generic row; 13,713 of 23,614 rows share no word with the saved name | no | step 1 |
| `1 tab daily #30` ends on its first day | all 70 wordings of a count that are read, when no length stands beside it | after 30 days, because its default of 30 happens to fit | step 1 |
| Wrong quantities from ordinary wording | most of the groups P1 to P68 | mostly no number: the default of 30 is saved without a notice, or the save is refused | step 1, as far as the gates show |
| A renewal changes its length when the quantity is a pack or differs from the directions | 11 of 14 chosen cases; 55 of 1,456 in a random sample | 7 of 14 | step 1 |
| The older editor turns `20 mg` into `2 mg` | yes | yes | its removal |
| A number on the card contradicts words or fields without a notice | 14.4 % of the tried series of edits | not measured | step 2 |

### What changes in the five-checkpoint plan

| Checkpoint | Now |
| --- | --- |
| 1, parser | stays as the core of step 1, with the seven wrong answers of the review and those found here |
| 2, card state and services | becomes step 2: one value instead of seven flags, no delegates, no new save service |
| 3, all actions | falls out, except the edit command and the check at the save |
| 4, all pages | falls out, except the script of the card (step 3) and the older editor |
| 5, coverage and verification | the blind set and the signatures belong to step 1, before the first merge |

By my estimate about two thirds of the code that it would write or change is outside the scope you set on 24 December, after that plan was written.

### Not doing

- **A third reader.** A small closed grammar was built as a trial: 74 % of the right numbers on hidden answers and 186 false ones in 4,345 rows.
- **A language model, automatic spelling correction, learned word lists.** The reader has to give the same answer every time and say why.
- **A check that compares all possible readings.** Tried: it catches 25 of 140 wrong numbers and loses 137 of 2,959 right ones.
- **Conversion of whole pages and actions, a new save service.** Outside this part.

## Decisions

"Tried" means that the joined repairs already follow the recommendation. "The key" is the answer key with its 45 written rules; no clinician has signed them. Item 1 of step 1 can start today. Without an answer the work follows the recommendations, except 1, 20 and 22, which wait for you. For 23 and 24 you have to apply a change in `.github`, and only you can ask a lawyer (21).

### Already decided by you

- This plan replaces the five-checkpoint plan of 23 December (decision 6, on 24 December).
- The older full-page editor (`WriteScript.jsp`) is removed; the prescribing card takes its place (decision 2, on 24 December).
- The part that reads and calculates directions is replaced entirely; the rest of the card only where this part needs it.
- This level of development happens on the beta branch.
- The published directions are kept, merged with this work, given licence records, and used for reference and validation.
- Your decisions in `package-info.java` (from L75) stay: an unexplained number withholds the quantity (D2 in that file), insulin and other units have none until #7335 is settled (D4 in that file), what can be read two ways has none. These are not the findings D2, D4 and D5 of this report. Three recommendations below touch one of them: 5 (D5 in that file, marked "to be confirmed at sign-off"), 13 (the eye question of #7223) and 14 (`1 tab M/W/F x 10 days` is blank today and would give 5).

### Needed before the reader's rules change

| | Decision | Recommendation | What it costs |
| --- | --- | --- | --- |
| 1 | Who checks the answers, and how good must they be? | Two people who have not seen the parser write the blind set. A prescriber and a pharmacist who have not worked on it sign the changed answers. At most 1 wrong in 473 numbers for the beta, 1 in 300 proved for the full release | Only you can name the people. About 620 new directions, later about 1,900, and a new set after each failure. 4,769 of 8,657 answers of the key differ from the release, under 44 rules |
| 2 | Remove the older full-page editor ("Step 3 Write the Prescription", `WriteScript.jsp`)? | **Decided on 24 December: yes.** This goes further than "only as needed" | Directions built from fields, the PRN checkbox, the suggested range, the phrase list and the box for own instructions are lost |
| 3 | Count an as-needed drug up to the written maximum, for a day or for the whole course, also when its frequency allows more (`1-2 tabs q4-6h prn, max 8 tabs a day x 10 days`, blank today)? Without a frequency #7327 already counts the maximum | Yes, in whole doses, shown as `at most 80` (tried without the words). Regular doses above the maximum stay blank | Changes the rule `maximum-exceeded` and about 40 answers of the key. Whole doses also lower numbers that #7327 shows now: `2 tabs prn, max 5 tabs a day x 10 days` goes from 50 to 40. For opioids this fills in the largest amount allowed. Open: is `1 tab BID prn, max 3 a day x 10 days` 20, 30 or none? |
| 4 | Save the default quantity (usually 30) when nobody wrote one? | None when there are no directions. When only the length is missing, keep the 30 and mark it as default | 44 of 601 everyday cards have such a 30 on #7327, 15 of them as needed |
| 5 | Calculate from a dose in mg for a drug of unknown strength? It concerns typed names: `Take 900 mg TID x 30 days` for `Gabapentin` gives 90 today | No number, with a notice that the strength is missing (measured in a separate copy, not in the patch) | Changes your D5 in `package-info.java` and the rule `strength-not-known`; 144 answers of the key become blank. On the published texts 183 of 811 numbers go: 156 that count as right today and 27 wrong. Of 63 everyday directions with a typed name 41 lose a plausible number and 21 a wrong one |
| 6 | Does this plan replace the five-checkpoint plan of 23 December? | **Decided on 24 December: yes.** The handover comment on #7327 says so | None |

### Needed while step 1 is built

| | Decision | Recommendation | What it costs |
| --- | --- | --- | --- |
| 7 | Round a volume up to whole millilitres? | No: 112.5 mL stays 112.5 mL, with its unit. Whole tablets are still rounded up | A new rule. 69 answers of the key for liquids come to a part and change (57 written in mL or spoons, 12 dosed in mg) |
| 8 | How strict is the check for unread words? | As tried, plus every wording that the sentence gate still finds | It stops 39 to 54 % of wrong wordings it has never seen, and takes the number from about 12 % of harmless remarks. It also blanks 43 answers of the key, against its rules `remark-beside` and `dose-may-change`. A stricter form stops 70 % and takes 24 % |
| 9 | May a field contradict the directions? | No. It may fill a gap | A wrong dose is corrected in the words, not in the field |
| 9a | Does the save on the server also stop for an abbreviation that the clinic has forbidden (setting `policy`, for example `QD`)? Today only the page does (`RxWriteScript2Action.java:2213-2214`) | Yes, with the same question | A save through another way is refused more often |
| 10 | Does a typed quantity stay when the directions change? | Yes, with `directions come to 14` beside it (tried, the notice in English only) | A typed number stands until somebody reads the notice |
| 11 | Does the quantity of an old prescription stay when its directions change? | It is counted again, with `was 14`, unless it never matched its directions, such as 1 inhaler. When the new directions give no number, it is emptied | Tried without the words `was 14`: 106 of 116 right. In the other 10 the new directions give no number, and the patch keeps the old one |
| 12 | Which dose and frequency are stored for a course in steps? | None; the field shows "several steps" | About 390 answers of the key and its rule `steps`. eForm lists that need a dose have to cope |
| 13 | May an eye direction be saved that is clear but cannot be counted? | Yes, with a blank quantity | Narrows the eye question of #7223 to directions with two readings |
| 14 | Part weeks and half days? | The highest possible number, as the key already has it for `1 tab OD 5 days per week for 10 days` (8 tablets) | A few tablets more in rare courses. #7327 shows nothing for them today; the gate file accepts both |
| 15 | What does a written length mean with refills? | `1 tab daily x 90 days`, 30 tablets, 2 refills: the length covers all fills (tried) | None known |
| 16 | Days on and off without a total (`5 days on, 2 days off`)? | No number | Some texts stay blank |
| 17 | Is an emptied quantity none? | Yes (tried) | The default does not come back by itself |
| 18 | What does an empty stored default quantity mean (tracker #7483, P2-405)? | The same as no stored default: 30, marked as default | Today such a card is saved without a quantity and ends the same day |

### Needed before step 1 is merged

| | Decision | Recommendation | What it costs |
| --- | --- | --- | --- |
| 19 | How are answers kept that nobody checked? | Marked `recorded, not checked`: they show changes, they never count as right | None |
| 20 | Add more published directions? | The authors' labels of PxCorpus, HAS annex 3, Yang 2018, the 16 sentences of California and the Scottish test directions. Not the prescriptions of Goud 2019, which hold dates and names | HAS and Yang are real, de-identified directions of others. The licences allow it; whether you want them is your decision |
| 21 | Ask a lawyer? | Only about the four questions under "Published work" | |

### Housekeeping

| | Decision | Recommendation |
| --- | --- | --- |
| 22 | Licence header of the 77 new files | One rule. Today the plan of 20 December (`docs/superpowers/plans/2026-12-20-release-2026.08-gpl3-header-relicense.md:17`) and `docs/copyright-header-carlos.md:38, 49-52, 121` say different things |
| 23 | SpotBugs alerts for case folding | For the reader's package one entry for each of about five methods in the exclude filter, which you apply, instead of a class `AsciiCase`. This is an exception to `docs/static-analysis-workflows.md:190` (an annotation at the place), because the package may import only the JDK. The two alerts at `RxUtil.java:753-754` get the usual annotation |
| 24 | A browser check of the card in pull-request jobs | Yes; it needs a change in `.github`. Today one of 13 checks for directions runs there |

## Published work: what is used, whether we may, and how it is cited

**Short answer.** Yes, published work helps, mostly as test data and as proof of a rule. I found no published reason to give up the rules. Texts are copied only from sources whose licence fits AGPL-3.0-or-later. Ideas, numbers and methods are free to use and are cited. The licence of every source in the first two tables was read on 24 December 2026, at the source or, for Yang 2018, in PubMed Central; a second agent checked 132 sources. This is careful reading, not legal advice.

### Directions that are kept and merged with #7327

Results of the pull request are written right / withheld / rightly blank / wrong. The first six rows are measured on the rows of the answer key, the last two on the recorded lists.

| Source | Licence | Where | Result on the pull request |
| --- | --- | --- | --- |
| NHS Digital, [Dose Syntax Implementation](https://nhsconnect.github.io/Dose-Syntax-Implementation/) | [OGL v3.0](https://www.nationalarchives.gov.uk/doc/open-government-licence/version/3/) | `published-nhs.tsv`, 12 | 10 / 0 / 2 / 0 |
| HL7 International, FHIR [R4](https://hl7.org/fhir/R4/) and [R5](https://hl7.org/fhir/R5/) examples | [CC0 1.0](https://hl7.org/fhir/R4/license.html) | `published-fhir.tsv`, 26 | 24 / 0 / 1 / 1 |
| Selby, [doseminer 0.2.1](https://cran.r-project.org/package=doseminer) | MIT, © 2021 David Selby | `published-doseminer.tsv`, 25 | 22 / 1 / 2 / 0 |
| [Karystianis, Sheppard, Dixon, Nenadic 2016](https://link.springer.com/article/10.1186/s12911-016-0255-x), doi 10.1186/s12911-016-0255-x | CC BY 4.0 | `published-karystianis.tsv`, 25 | 21 / 0 / 4 / 0 |
| McTaggart et al. 2018, [doi 10.1093/ije/dyx264](https://doi.org/10.1093/ije/dyx264) | CC BY 4.0 | `published-mctaggart.tsv`, 4 | 4 / 0 / 0 / 0 |
| Kocabiyikoglu et al. 2022, [PxCorpus](https://doi.org/10.5281/zenodo.6482587), paper [arXiv 2207.08292](https://arxiv.org/abs/2207.08292) | CC BY 4.0 | `pxcorpus.tsv`, 233 with an answer | 205 / 3 / 21 / 4 by the key; 209 / 14 / 5 / 0 in the 228 rows that two later readers answered. The key says `none` for 16 rows only because the parser could not read them (D10) |
| The same | CC BY 4.0 | `recorded/pxcorpus.tsv`, 1,727 | 564 numbers: 554 right, 10 wrong |
| U.S. FDA, [adverse event files](https://fis.fda.gov/extensions/FPD-QDE-FAERS/FPD-QDE-FAERS.html), nine quarters | public domain, [CC0 1.0](https://open.fda.gov/license/), [stated for this database](https://open.fda.gov/data/faers/) | `recorded/faers.tsv`, 27,978 | 247 numbers: 203 right, 44 wrong; 17 of the 44 are one infusion wording, 17 are form labels such as `DOSE #1` |

**How they are recorded.** The first commit on `claude/bold-maxwell-c8xmzb` holds them, on top of the answer-key branch (16 files). It adds `REUSE.toml` (copyright and licence of every file by name), a `README.md` (work, authors, link, licence, what was changed), a section "Published directions" in the guide `docs/sig-parser.md`, entries in `NOTICE.md` and `debian/copyright`, the parser guide in the list of `docs/REUSE.toml`, and a note in every altered row. The texts of MIT, CC0 and OGL are already on that branch. The `reuse` tool finds a record for every file of the folder and for the guide, and the key's own tests fail in the same rows as before the patch (253 of 8,657 with the reader of #7327).

**What had to be corrected first**

- 15 rows of the doseminer file came from its list "Adapted from CPRD common dosages". No terms of CPRD could be opened, so the rows are replaced by our own wording.
- The FDA script counted drug records instead of cases: 7,772 of 35,784 texts come from fewer than ten cases, 993 from a single one. It now counts cases, and leaves out full dates and 27 notes that are no directions.
- 9 rows of `review-7327.tsv` were borrowed from the listed sets but stood under our own name. They now stand with their source or are reworded.
- 60 more rows of our own (58 in `review-7327.tsv`, 2 in `development.tsv`) were dosage texts of FDA reports; most come from a single case. They are written anew with other amounts, and a second reader who saw no answer worked them out again. This reader left one wording open, `6 capsules, 3 AM and 3 PM x 7 days`, which stands in both files; the key says so beside its 42. Short everyday wordings such as `Take 1 tab BID` can still stand in both.
- `RxUtilComprehensiveParserUnitTest.java:667` says "from open-source SIG sets" and names none. The heading came with commit `5efe510dee` of 15 December, above 47 directions. 40 of them are still there; 30 others were added below it later. No commit says where the 47 come from. I found only three of them in a published set, everyday sentences such as `Use as directed`. Only you can say where they come from. If they are your own wording, the heading is all that has to change.

**Four small questions for a lawyer.** Karystianis and six doseminer rows go back to CPRD's table, although others published them under an open licence. Many sentences of PxCorpus were read aloud from examples in medical textbooks. The FDA field holds the words of the people who reported; CC0 does not settle privacy. The GNU pages could not be opened, so the fit of OGL v3.0 rests on its own text.

### Directions worth adding, if you agree

| Source | Licence | Use | Result on the pull request |
| --- | --- | --- | --- |
| Goud et al. 2019, data, [Zenodo 5004798](https://zenodo.org/records/5004798) | CC0 1.0 | The best outside test: real US prescriptions with the prescriber's quantity. Do not copy it: some rows hold dates, a phone number or a doctor's name. 693 rows were never opened and can serve once as the last test | 300 opened: 248 numbers, 247 right, 1 wrong |
| PxCorpus, the authors' labels | CC BY 4.0 | An answer that nobody here wrote, for 322 texts | 251 right, 67 withheld, 1 wrong, and 3 where the arithmetic of the labels does not apply |
| Haute Autorité de Santé 2025, [Structuration de la posologie](https://www.has-sante.fr/jcms/p_3555137/fr/structuration-de-la-posologie-des-medicaments), annex 3 | [Licence Ouverte 2.0](https://www.data.gouv.fr/datasets/textes-des-publications-de-la-has-7/) for the text collection on data.gouv.fr; take the text from there | Real French directions; French of France, not of Quebec | 42 that can be counted: 19 right, 23 withheld |
| Yang et al. 2018, [doi 10.18553/jmcp.2018.17404](https://doi.org/10.18553/jmcp.2018.17404) | CC BY 4.0 | How differently one direction is written | 75 wordings, with 30 days added where no length is written: 61 right, 4 withheld, 10 rightly blank, 0 wrong |
| [California, 16 CCR 1707.5](https://www.law.cornell.edu/regulations/california/16-CCR-1707.5) | public domain | 16 standard label sentences | 102 variants: 90 right, 12 withheld |
| Public Health Scotland, [dose-instruction-parser](https://pypi.org/project/dose-instruction-parser/) | MIT, © 2024 royashcenazi and others | Test directions | 78, most with a length added: 44 right, 18 withheld, 13 rightly blank, 2 wrong (parts of a millilitre rounded up), 1 debatable (`1 tab daily for up to a year` gives 365) |

### Rules and methods: cited, nothing copied

| What the plan does | Source | What it says, and its limit |
| --- | --- | --- |
| Counts an as-needed drug up to the written daily maximum | [BC PharmaCare Policy Manual 8.3](https://www2.gov.bc.ca/gov/content/health/practitioner-professional-resources/pharmacare/pharmacare-publications/pharmacare-policy-manual-2012/pharmacyfees-subsidies-providerpayment/frequency-of-dispensing-fee-limits); [FHIR R4 `maxDosePerPeriod`](https://hl7.org/fhir/R4/dosage-definitions.html); [Health Canada panel 2017](https://www.canada.ca/en/health-canada/services/drugs-health-products/drug-products/scientific-expert-advisory-panels/opioid-use-contraindications/record-proceedings-2017-03-24.html) | BC: "calculate the days' supply based on the maximum dosage per day indicated on the prescription". That rule goes from the quantity to the days; we use the same rate the other way round |
| Says "at most 40", not "40" | Goud 2019, data; [Daoust 2024](https://doi.org/10.1503/cmaj.231640) (CC BY-NC-ND) | By our own count in this data, US prescribers wrote the highest use in 40 % of 1,396 as-needed opioid prescriptions and less in 49 %. In Quebec and Ontario emergency patients did not use 63 % of the opioid they got |
| Lets a field fill a gap, but not contradict the words | [Palchuk 2010](https://doi.org/10.1136/jamia.2010.003335); [Singh 2009](https://doi.org/10.1001/archinternmed.2009.102); [ISMP Canada 2018](https://ismpcanada.ca/wp-content/uploads/ISMPCSB2018-i10-ePrescribing.pdf); [Lester 2022](https://doi.org/10.1093/jamia/ocac124) | Words contradicted the fields in 16.1 % of prescriptions with free text (Palchuk) and in 19 % in a US study that ISMP Canada cites. Singh: about 1 % of all computer prescriptions, 5.3 % of a sample with comments. Lester: 10.3 % of coded directions had a quality problem |
| Keeps a typed quantity and shows what the directions come to | [Slovis 2020](https://doi.org/10.2196/16199), CC BY 4.0 | Written and counted length agreed in 42 % of 72,314 opioid prescriptions |
| Gives no quantity that nobody wrote | [Montoy 2020](https://doi.org/10.1001/jamainternmed.2019.6544); [Bachhuber 2021](https://doi.org/10.1001/jamanetworkopen.2021.7481), CC BY | Changing the default changed what was prescribed. US opioids |
| Lets no word pass unread | [RxSig](https://bitbucket.org/opencds/fhir-utils/), Apache-2.0; [Haaker 2025](https://doi.org/10.1093/jamiaopen/ooae153), CC BY 4.0 | "If any numbers other than dates remain in the leftover sig text, the algorithm tags the extracted sig data as uncertain." 71 wrong against 179 for GPT-4o, on the daily dose of heart failure drugs |
| Checks the border between two phrases | [Mascarenhas 2014](https://doi.org/10.1016/j.scico.2014.01.012), [arXiv 1304.3177](https://arxiv.org/abs/1304.3177) | Why the first rule that fits hides the other readings |
| Accepts at most 1 wrong in 473 | [Eypasch 1995](https://doi.org/10.1136/bmj.311.7005.619); [Littlewood and Wright 1997](https://doi.org/10.1109/32.637384); [Geifman 2017](https://arxiv.org/abs/1705.08500) | How many tests prove how small an error rate. Eypasch gives the rule for no error at all; 473 is our own exact calculation in that manner |
| Uses a blind set once | [Dwork 2015](https://arxiv.org/abs/1506.02629); [Thompson 2020](https://doi.org/10.7554/eLife.53498), CC BY 4.0 | Using a test set again and again to decide on changes can easily overfit to it. Dwork also gives a method for safe reuse, which the plan does not use |
| Tests with sentences that must, or must not, change the answer | [Ribeiro 2020](https://aclanthology.org/2020.acl-main.442/), CC BY 4.0; [Segura 2016](https://doi.org/10.1109/TSE.2016.2532875) | This found the warnings that are ignored in front of the directions (P60) |
| Weighs errors by how often a wording is used | McTaggart 2018 | 0.27 % of the texts make up 88.85 % of the prescriptions |

**arXiv in particular.** Useful: 2207.08292 (PxCorpus, CC BY 4.0, the only one with text that is copied), 1304.3177, 1506.02629 and 1705.08500 (arXiv's own licence: cite, copy nothing), [2303.16857](https://arxiv.org/abs/2303.16857) (CC BY 4.0: people miss wrong readings when they check them, so showing the reading back is an aid and no safety net) and [2005.10899](https://arxiv.org/abs/2005.10899) (CC BY-NC-ND: a written maximum overrides the rest).

**What the literature does not give.** No source measures how often a rule-based reader gives a wrong quantity. Most numbers come from US chains, hospitals or opioids; none from a Canadian clinic. A language model is not proposed. In Haaker's test GPT-4o gave more wrong values than the rules (179 against 71) but also more right ones (7,051 against 6,845), with no significant difference overall. In a French test of 129 directions ([Bobkova 2025](https://arxiv.org/abs/2506.19525), CC BY 4.0) an older system, a trained recogniser followed by rules, got 85 %, a tuned language model 84 %, both together 91 %. In an abstract of December 2026 ([JMIR AI](https://doi.org/10.2196/105062)) a language model followed by code agreed better with the charts than a simple rule reader (0.83 against 0.23, steroid doses). It is still not proposed, because nobody can check why it chose a number.

**Wrong in the design review of the first parser.** PMC4525262 is Wang et al. 2015, not Sohn's MedXN; MedXN is [doi 10.1136/amiajnl-2013-002190](https://doi.org/10.1136/amiajnl-2013-002190).

**Where the references go.** For the directions: the README of the test folder and the section "Published directions" of `docs/sig-parser.md`, both in the licence patch. For the rules and methods: a section "Sources" at the end of that guide and the short name of the source in `decisions.tsv`, both in step 1. Not into code comments.


## Limits of this review

**Run by me or by an agent, on the head commit:** the reader on 46,168 known directions and more than 400,000 made ones; the card and the real save action with a mocked database; the page scripts in a browser; the rule that joins equal drugs in the medication list, and the frequency field of both CDS exports; the unit tests of the package `prescript` (6,680 on the head, all pass); the Node tests of the prescription pages (766 in 45 files, all pass; the 11 files that touch this part hold 313).

**Read, not run:** print, fax and HL7 output; the pages of the medication list and the encounter; the rest of the CDS export; the packaged firewall rules; the later merge into `develop`.

**Not run:** the integration tests against MariaDB (the pull request's own job ran them on this commit, green), the full Playwright suite, a build of the packages.

**The joined repairs are not a finished patch.** They have no tests of their own. Six repairs are not in them: S5 (the page), S6 (the medication list), S10, S20, P42 and P58. They also carry marks of a trial: two notices in English only, a count passed as `=56` in the field for unread words, a `// TRIAL:` comment, and the old static default quantity left without a caller. With them 98 of 6,680 unit tests change:

- 48 call a method that has a new parameter.
- 31 pin a rule that changes on purpose: as needed counts up to the written maximum (16), the length of finished steps (7), the shared default quantity (4), an emptied quantity is none (3), the picked name is saved (1).
- 8 fail only because I marked the test card's 30 as a default quantity.
- 11 for other reasons. In 7 a right number is now withheld: `Take 1-2 tabs daily x 30 days, start with 1 tab, increase to 2 if needed` (60), `Take 1-2 tabs at bedtime x 7 days, second tab if needed` (14), `Take 1 tab now, another in 2 hours if needed. Disp 6` (6), three rows of the kind `Take 1 tablet once only. INR 2.0 - 3.0 twice weekly for 2 weeks` (1), and one row of administration advice (7). In 3 a second doubt is recorded beside the first. In 1 the test expects 0 where 2 is right: `1 tab every 2 weeks on Monday for 15 days starting Monday`.

**The sets of directions have limits too.** The 601 everyday directions were written by one agent, not by a prescriber. Four of them are counted as decision 3 proposes; by today's rule they are rightly blank, and the second row of the table at the top would read 533 for #7327 and 530 with the joined repairs. The 300 US prescriptions are mostly opioids after surgery. The FDA texts are notes in reports of side effects; few of them name a length. The answers to the published texts come from two AI readers that saw no program, and a third that settled the differences; no person has checked them. No clinician has checked the answer key or the gate directions either. PxCorpus is French, partly read aloud from textbook examples. None of the sets was measured in a Canadian clinic.

**Licences.** Read with care, not legal advice. In our own files only borrowed rows from the listed sets and from 53 FDA quarters were searched for, so a row from another source could still be there.
