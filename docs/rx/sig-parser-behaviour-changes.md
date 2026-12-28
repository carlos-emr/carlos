<!--
  SPDX-FileCopyrightText: 2026 CARLOS Contributors
  SPDX-FileCopyrightText: 2021 David Selby
  SPDX-FileCopyrightText: 2022 Ali Can Kocabiyikoglu, François Portet, Prudence Gibert, Hervé Blanchon, Jean-Marc Babouchkine and Gaëtan Gavazzi
  SPDX-License-Identifier: AGPL-3.0-or-later AND MIT AND CC-BY-4.0
-->

# Prescription directions: what changed against release 2026.08

> **Clinical review pending.** This ledger compares the `prescript.sig` parser on [PR #7327](https://github.com/carlos-emr/carlos/pull/7327) against release `2026.08` (`RxUtil` at `43a1cdf8fb`) across all **8,657 rows** in [`src/test/resources/prescript/sig/answer-key/`](../../src/test/resources/prescript/sig/answer-key/) and every reading rule in [`decisions.tsv`](../../src/test/resources/prescript/sig/decisions.tsv). All directions are synthetic or taken from publicly licensed corpora (no real patient records). Clinician and pharmacist review is required before treating these rules as clinically signed off.

A dash (`—`) means the parser withholds a suggested quantity so the prescriber reviews and enters it manually. An eye clarification, a reversed dose/frequency/length range (`REVERSED_BOUNDS`), or a conflicting explicit dispensing count (`DISPENSING`) blocks issue until the directions are clear; other withholding reasons allow manual review and entry. See the [SIG parser guide](../sig-parser.md) for the complete specification.

The French rivaroxaban example comes from [PxCorpus](https://doi.org/10.5281/zenodo.6482587)
(Kocabiyikoglu et al., 2022, [CC BY 4.0](../../LICENSES/CC-BY-4.0.txt)). The
“1 x 5 ml spoon” example comes from [doseminer](https://cran.r-project.org/package=doseminer)
(David Selby, 2021, [MIT](../../LICENSES/MIT.txt)). Both directions appear
as recorded in the [answer key](../../src/test/resources/prescript/sig/README.md).
CARLOS provides the analysis under AGPL-3.0-or-later.

## Follow-up in [PR #7602](https://github.com/carlos-emr/carlos/pull/7602)

The comparison below preserves the original #7327 snapshot. Five additional [synthetic regression cases](../../src/test/resources/prescript/sig/answer-key/review-7602.tsv) compare the consolidated PR at `08544624` with the fixes from review.

| Scenario | Original quantity | Revised quantity | What the prescriber sees |
| --- | ---: | ---: | --- |
| Six tablets once daily for four weeks with “NOT DAILY” | 168 | — | Resolve the frequency before saving |
| Six tablets once weekly for four weeks with “NOT DAILY” | 24 | 24 | Consistent warning |
| One tablet per day for seven days with “Pas tous les jours” | 7 | — | Resolve the frequency before saving |
| One tablet every other Monday and every other Wednesday for eight weeks | 4 | 8 | Both weekdays counted |
| One tablet daily for seven days with “Stop after 1 dose” | 7 | — | Review the conflicting course length |

The [weekday tests](../../src/test/resources/prescript/sig/answer-key/synthetic-weekdays.tsv) compare the review
revision `a04c3719cec` with the subsequent fixes. An unrecognized weekday restriction could leave an unrestricted
daily dose. The revised parser counts the named days or withholds a total when the wording is ambiguous.

| Scenario | At `a04c3719cec` | Revised quantity | Reason |
| --- | ---: | ---: | --- |
| `t/th` followed by three tablets each morning for 21 days | 63 | 18 | Six treatment mornings |
| `m/w/f` followed by one tablet twice daily for 14 days | 28 | 12 | Six treatment days |
| `sa/su` followed by 50 mg daily for 21 days, using 25 mg tablets | 42 | 12 | Two tablets on each of six weekend days |
| One tablet daily for 14 days with “Do not take on Sat or Sun” | 14 | — | The exclusion requires review |
| `1 T/Th/Sa` for two weeks | 6 | — | T could mean Tuesday or tablet |

Six more [synthetic review cases](../../src/test/resources/prescript/sig/answer-key/review-7602.tsv) compare
the parser at `ea9f79e5bcc` with the fixes prompted by the [PxCorpus review](https://github.com/carlos-emr/carlos/issues/7628).
The eye examples state the site explicitly. A wash that merely mentions the eyes can still be ambiguous.

| Scenario with no product selected | At `ea9f79e5bcc` | Revised quantity | Reason |
| --- | ---: | ---: | --- |
| A product name, then both eyes, then one drop twice daily for seven days, in English or French | 14 | 28 | One drop for each eye on 14 occasions |
| The same course for the left eye | 14 | 14 | One treated eye |
| One tablet in the morning `1 jour sur 2` for nine days | — | 5 | Days 1, 3, 5, 7 and 9 |
| Two tablets in the evening `1 jour sur deux` for ten days | — | 10 | Two tablets on each of five evenings |
| One tablet every other day for six days, then two daily for four days, in French | — | 11 | Three tablets in the first step and eight in the second |

## Summary across all 8,657 answer-key rows

| Comparison against release 2026.08 | Rows | Share |
| --- | ---: | ---: |
| Identical answer (quantity, fields and question unchanged) | 3,591 | 41.5% |
| Same quantity, updated structured fields or save question | 891 | 10.3% |
| Quantity changed — `2026.08` gave none, PR #7327 now counts | 2,758 | 31.9% |
| Quantity changed — `2026.08` guessed a quantity, PR #7327 now withholds (`—`) | 1,059 | 12.2% |
| Quantity changed — both return a number, PR #7327 corrects it (or gives exact decimal volume/weight) | 358 | 4.1% |
| **Total rows in answer key** (across 15 TSV sets) | **8,657** | **100.0%** |
| Of which: conservative parser gaps (`gap=none`, key retains verified arithmetic) | 61 | 0.7% |

## High-risk drugs spotlight

Clinicians reviewing this PR should inspect these five high-harm drug categories first. Counts reflect all matching rows across the 8,657-row answer key (matching both product metadata and direction text).

| High-risk category | Rows in key | Any change vs 2026.08 | Quantity changed vs 2026.08 |
| --- | ---: | ---: | ---: |
| Methotrexate | 16 | 14 | 11 |
| Opioids | 59 | 51 | 41 |
| Warfarin and anticoagulants | 23 | 18 | 15 |
| Insulin | 12 | 3 | 0 |
| Children's liquids and pediatric suspensions | 190 | 123 | 107 |

### Methotrexate

Weekly dosing errors with methotrexate are a classic high-harm hazard. Every change below either enforces weekly-only schedules, avoids counting daily-except-MTX folic acid as daily, or preserves explicit `NOT DAILY` reminders.

Showing 11 of 11 quantity-changing rows (`num → num`: 0, `num → —`: 0, `— → num`: 11):

| Product | Directions | 2026.08 | PR #7327 | Rule / Reason |
| --- | --- | ---: | ---: | --- |
| METHOTREXATE · 2.5 MG · TABLET | `Methotrexate 15 mg PO once a WEEK, on Mondays, x 12 weeks. NOT DAILY.` | — | 72 | `days-of-the-week` |
| FOLIC ACID · 5 MG · TABLET | `Folic acid 5 mg once a week, the day after methotrexate, x 3 months` | — | 13 | `strength-converts` |
| FOLIC ACID · 1 MG · TABLET | `1 tab daily except Thursday (MTX day) x 8 weeks` | — | 48 | `days-of-the-week` |
| METHOTREXATE · 25 MG / ML · SOLUTION | `Methotrexate 0.8 mL (20 mg) SC q weekly x 4 weeks` | — | 3.2 | `name-is-no-dose` |
| METHOTREXATE · 2.5 MG · TABLET | `Methotrexate 15 mg (6 tabs) ONCE WEEKLY on Mondays x 12 weeks. NOT DAILY` | — | 72 | `days-of-the-week` |
| FOLIC ACID · 1 MG · TABLET | `folic acid 1 tab daily except on methotrexate day x 12 weeks` | — | 72 | `days-of-the-week` |
| METHOTREXATE · 2.5 MG · TABLET | `METHOTREXATE 15 MG (6 TABS) ONCE WEEKLY ON FRIDAY X 12 WEEKS. NOT DAILY` | — | 72 | `days-of-the-week` |
| METHOTREXATE · 2.5 MG · TABLET | `METHOTREXATE 6 TABS ONCE A WEEK ON SUNDAYS X 12 WEEKS - NOT DAILY` | — | 72 | `days-of-the-week` |
| FOLIC ACID · 1 MG · TABLET | `Folic acid 1 tab daily except methotrexate day x 12 wks` | — | 72 | `days-of-the-week` |
| METHOTREXATE INJECTION · 25 MG / ML · SOLUTION | `MTX 25 mg/mL 0.6 mL (15 mg) SC q weekly x 10 wks` | — | 6 | `dose-wording` |
| PMS-METHOTREXATE · 2.5 MG · TABLET | `Methotrexate 15 mg PO ONCE A WEEK (Mondays) x 12 weeks. NOT DAILY` | — | 72 | `days-of-the-week` |

### Opioids

Opioid dispensing quantities govern overdose and diversion risk. Changes below remove the `2026.08` product-number trap (`Tylenol with codeine No 3` previously counted dose=3), cap PRN opioids at written daily/course maximums (`at most`), honour explicit pharmacy `Mitte` counts, and preserve exact fractional parenteral/liquid volumes.

Showing 17 of 41 quantity-changing rows (`num → num`: 3, `num → —`: 2, `— → num`: 36):

| Product | Directions | 2026.08 | PR #7327 | Rule / Reason |
| --- | --- | ---: | ---: | --- |
| TYLENOL WITH CODEINE NO. 3 TAB · 300.0mg 30.0mg 15.0mg · TABLET | `Take 1 Tylenol 3 q4h x 5 days` | 90 | 30 | `name-is-no-dose` |
| TYLENOL WITH CODEINE NO. 3 TAB · 300.0mg 30.0mg 15.0mg · TABLET | `Take 1 tylenol with codeine no 3 q4h x 5 days` | 90 | 30 | `name-is-no-dose` |
| TYLENOL WITH CODEINE NO. 3 TAB · 300.0mg 30.0mg 15.0mg · TABLET | `Take 1 Tylenol No. 3 q4h x 5 days` | 90 | 30 | `name-is-no-dose` |
| TYLENOL WITH CODEINE NO. 3 TAB · 300.0mg 30.0mg 15.0mg · TABLET | `Take 1 tab q4h x 5 days #3` | 30 | — | `pharmacy-count-differs` (DISPENSED_DIFFERS) |
| TYLENOL WITH CODEINE NO. 3 TAB · 300.0mg 30.0mg 15.0mg · TABLET | `Take 1 tab TID x 1 day #3` | 3 | — | `gap` (gap: UNREAD_TEXT) |
| TYLENOL WITH CODEINE NO. 3 TAB · 300.0mg 30.0mg 15.0mg · TABLET | `Tylenol #3 1 tab q4h PRN #30` | — | 30 | `written-count` |
| TYLENOL WITH CODEINE NO. 3 · TABLET | `Take Tylenol #3 1 tab q6h x 5 days` | — | 20 | `name-is-no-dose` |
| TYLENOL WITH CODEINE NO. 3 · 300 MG / 30 MG / 15 MG · TABLET | `1-2 tabs q6h prn severe pain ↵ #20, no refills` | — | 20 | `written-count` |
| HYDROMORPHONE · 1 MG · TABLET | `1 mg q4h prn x 3 days, max 6 mg/day, keep locked up` | — | 18 | `up-to-the-maximum` |
| PMS-HYDROMORPHONE · 1 MG · TABLET | `HYDROMORPHONE 1-2 TABS PO Q4-6H PRN SEVERE PAIN X 3 DAYS` | — | 36 | `range-at-the-highest` |
| FENTANYL · 25 MCG / HOUR · PATCH | `Apply 1 patch q72h x 30 days. Rotate sites. Fold used patches in half and return to pharmacy.` | — | 10 | `frequency-wording` |
| DILAUDID · 1 MG · TABLET | `Dilaudid 1 mg, 1 à 2 co aux 4 heures PRN, maximum 8 co par jour, x 5 jours` | — | 40 | `up-to-the-maximum` |
| SUBOXONE · 8 MG / 2 MG · TABLET | `Suboxone 2 tabs SL daily x 7 days ↵ Witnessed ingestion at pharmacy, no carries` | — | 14 | `name-is-no-dose` |
| MORPHINE · 5 MG / ML · SOLUTION | `0.5-1 mL PO/SL q1h prn pain or SOB, max 12 doses/24h, 5 day supply` | — | 60 | `up-to-the-maximum` |
| PERCOCET · 5 MG / 325 MG · TABLET | `Percocet 1 tab q6h prn. Mitte: 12 (twelve) tabs. No refills.` | — | 12 | `written-count` |
| KADIAN · 100 MG · CAPSULE (EXTENDED RELEASE) | `Kadian 3 caps PO OD, witnessed, open and sprinkle on apple sauce, 7 d` | — | 21 | `name-is-no-dose` |
| PMS-OXYCODONE · 5 MG · TABLET | `oxycodone 5 mg 1 tab q6h prn. Total 40 tabs, part fills of 20 tabs q5days` | — | 40 | `written-count` |

### Warfarin and anticoagulants

Anticoagulant doses vary by day of week or INR. Changes below parse alternating/day-of-week tablet schedules cleanly and withhold whenever directions instruct the patient to adjust by INR or omit a fixed schedule.

Showing 12 of 15 quantity-changing rows (`num → num`: 0, `num → —`: 0, `— → num`: 15):

| Product | Directions | 2026.08 | PR #7327 | Rule / Reason |
| --- | --- | ---: | ---: | --- |
| *(none)* | `rivaroxaban 15 milligrammes 1 comprimé matin et soir pendant 3 semaines` | — | 42 | `french` |
| APIXABAN · 5 MG · TABLET | `Apixaban 10 mg BID x 7 days ↵ then 5 mg BID x 23 days` | — | 74 | `steps` |
| ENOXAPARIN · 40 MG / 0.4 ML · SOLUTION | `Enoxaparin 40 mg SC once daily at 1800 x 28 days` | — | 11.2 | `strength-converts` |
| APO-WARFARIN · 5 MG · TABLET | `Warfarin 5 mg Mon/Wed/Fri, 2.5 mg all other days x 4 weeks. INR q weekly` | — | 20 | `days-of-the-week` |
| COUMADIN · 1 MG · TABLET | `Take as directed by anticoagulation clinic. Mitte 100` | — | 100 | `written-count` |
| RIVAROXABAN · 15 MG · TABLET | `Rivaroxaban 15 mg PO BID with food x 21 days` | — | 42 | `strength-converts` |
| APIXABAN · 5 MG · TABLET | `apixaban 10 mg bid x 7 days then 5 mg bid x 83 days` | — | 194 | `steps` |
| ENOXAPARIN · 100 MG / ML · SOLUTION | `enoxaparin 40 mg subcut daily x 28 days post op` | — | 11.2 | `strength-converts` |
| WARFARIN · 2.5 MG · TABLET | `warfarin 5 mg daily except 2.5 mg Mon and Fri x 4 weeks` | — | 48 | `days-of-the-week` |
| WARFARIN · 1 MG · TABLET | `Warfarin 4 mg alternating with 5 mg every other day x 30 days` | — | 135 | `steps` |
| RIVAROXABAN · 20 MG · TABLET | `3 month supply, 1 tab daily with supper` | — | 90 | `dose-wording` |
| WARFARIN · 2.5 MG · TABLET | `Warfarin 5 mg daily except 7.5 mg Tues & Sat x 4 weeks. INR weekly` | — | 64 | `days-of-the-week` |

### Insulin

Insulin doses in units cannot safely be converted to vial/pen dispense counts without device packaging context, and sliding-scale or titration instructions change over time. PR #7327 consistently withholds calculated quantities (`DOSE_IN_UNITS` or `MAY_CHANGE`) across all insulin regimens.

No quantity changes in this category (12 rows in key; 3 structured-field/question updates only — every insulin dose in units or sliding-scale titration remains withheld `—`).

| Product | Directions | 2026.08 | PR #7327 | Rule / Reason |
| --- | --- | ---: | ---: | --- |
| INSULIN GLARGINE · 100 UNIT / ML · SOLUTION | `10 units sc at hs, go up 1 unit every night until fasting sugar under 7` | — | — | `fields-emptied` (MAY_CHANGE) |
| LANTUS · 100 UNIT / ML · SOLUTION | `Insuline glargine 10 unités SC HS x 30 jours` | — | — | `fields-filled` (DOSE_IN_UNITS) |
| LANTUS · 100 UNIT / ML · SOLUTION | `Lantus 14 units SC qhs, go up by 2 units q3 days until fasting BG under 7` | — | — | `fields-emptied` (MAY_CHANGE) |

### Children's liquids and pediatric suspensions

Pediatric liquids depend on accurate concentration conversion (`mg/5 mL`), exact fractional volumes (`mL` without rounding up to whole integers per Decision 7), ignoring chart weight remarks (`wt 12 kg`) when a fixed dose is already stated, and withholding uncalculated `mg/kg` doses.

Showing 25 of 107 quantity-changing rows (`num → num`: 19, `num → —`: 3, `— → num`: 85):

| Product | Directions | 2026.08 | PR #7327 | Rule / Reason |
| --- | --- | ---: | ---: | --- |
| 15 mg/5 mL · SYRUP | `2 tsp po q6h x 3 days` | 24 | 120 | `spoons` |
| 200 mg/28.5 mg per 5 mL · POWDER FOR SUSPENSION | `Give 4.5 mL (180 mg total) by mouth 2 (two) times a day for 10 days. Shake well.` | 40 | 90 | `dose-wording` |
| SUSPENSION | `2 tsp BID x 10 days. Mitte 200 mL` | 40 | 200 | `spoons` |
| 125 MG / 5 ML · POWDER FOR SUSPENSION | `7.5 mL p.o. t.i.d. x 7 days` | 158 | 157.5 | `exact-volume` |
| PMS-LACTULOSE · 667 MG / ML · SYRUP | `2 tbsp (30 mL) lactulose qhs x 14 days` | 28 | 420 | `spoons` |
| 250mg/5mL · SUSPENSION | `250 mg/5 mL: take 7.5 mL PO QHS for 7 days` | 53 | 52.5 | `exact-volume` |
| 250mg/5mL · SUSPENSION | `250 mg/5 mL: take 7.5 mL PO every twelve hours x1.5w` | 158 | 157.5 | `exact-volume` |
| 250mg/5mL · SUSPENSION | `250 mg/5 mL: take 7.5 mL PO once a day for 5 days` | 38 | 37.5 | `exact-volume` |
| 250mg/5mL · SUSPENSION | `Take 2.5 mL of 250 mg/5 mL PO every twelve hours x1.5w` | 53 | 52.5 | `exact-volume` |
| 250mg/5mL · SUSPENSION | `Take 2.5 mL of 250 mg/5 mL PO 2x/day for 1.5 weeks` | 53 | 52.5 | `exact-volume` |
| SUSPENSION | `Take 5 mL BID x 7 days. Dispense 100 mL` | 70 | — | `pharmacy-count-differs` (DISPENSED_DIFFERS) |
| AMOXI-CLAV · 400 MG / 57 MG / 5 ML · POWDER FOR SUSPENSION | `7 mL PO BID to complete 10 days total (3 days already given in hospital)` | 140 | — | `length-not-clear` (LENGTH_UNCLEAR) |
| 125 MG / 5 ML · POWDER FOR SUSPENSION | `5 mL (250 mg) PO TID x 10 days` | 150 | — | `strength-contradicts` (STRENGTH) |
| 200 mg/5 mL · POWDER FOR SUSPENSION | `Day 1: 8 mL. Days 2 to 5: 4 mL once daily.` | — | 24 | `steps` |
| SYRUP | `5-10 mL q4h prn cough, max 40 mL/day x 7 days` | — | 280 | `up-to-the-maximum` |
| 6 mg/mL · POWDER FOR SUSPENSION | `10 mL (60 mg) twice a day for five days - influenza A` | — | 100 | `length-wording` |
| 400 mg/5 mL · POWDER FOR SUSPENSION | `80 mg/kg/day div bid = 6 mL bid x 10 days` | — | 120 | `dose-wording` |
| 5 mg/5 mL · SYRUP | `Give 1 1/2 tsp at bedtime for 5 nights` | — | 37.5 | `spoons` |
| 10 mg/mL · POWDER FOR SUSPENSION | `Loading dose 15 mL tonight, then 7.5 mL every morning for 13 days` | — | 112.5 | `steps` |
| 4.0g/60.0ml · SUSPENSION | `Insert 60 mL rectally qhs x 30 days` | — | 1800 | `dose-wording` |
| SUSPENSION | `1 x 5 ml spoon 4 / day for 10 days` | — | 200 | `dose-wording` |
| SUSPENSION | `Take 250 mg (5 mL BID) x 7 days` | — | 70 | `dose-wording` |
| SUSPENSION | `2 x 5 ml spoons 3/day for 10 days` | — | 300 | `dose-wording` |
| POWDER FOR SUSPENSION | `Reconstitute with 5 mL. Give 2.5 mL BID x 7 days` | — | 35 | `dose-wording` |
| SYRUP | `Dilute 5 mL in 100 mL water, take BID x 7 days` | — | 70 | `dose-wording` |

## Policy rules confirmed in Step 1

Three product-level policy decisions are reflected across the parser and answer key:

1. **As-needed (PRN) doses with a written maximum (Decision 3, `up-to-the-maximum`):** When an as-needed direction states a daily, weekly, monthly, or course maximum (for example, `Take 1-2 tabs q4-6h prn, max 8 tabs daily x 5 days` or `1-2 tabs po q4-6h prn, do not exceed 3 g/day, x 10 days` on a `500 mg` tablet), the parser converts both strength-written doses and mass/strength caps through the single-ingredient product strength into dispensing units, intersects multiple written caps to the tightest bound independent of order, bounds partial trailing periods on weekly/monthly caps using the written schedule (while withholding unscheduled partial periods), counts in whole doses (`40`, `60`), and marks the answer `atMost=true` (`At most N` in the card notice). When no maximum is written and the interval range implies an upper bound, `range-at-the-highest` applies; when doses or caps cannot be bounded unambiguously, quantity is withheld.
2. **Unknown product strength withholds quantity (Decision 5, `strength-not-known`):** A strength dose (`Take 500 mg BID x 7 days`) with no known product strength no longer silently assumes one unit per dose (`STRENGTH_UNKNOWN` → `—`). Explicit counts (`Take 2 x 500 mg BID x 7 days` → `28`) and products whose typed name carries a bare number (`Lipitor 20` with `Take 20 mg daily x 30 days` → `30`) continue to count.
3. **Exact fractional volumes and weights (Decision 7, `exact-volume`):** Liquid volumes (`mL`) and weights (`g`) keep their exact terminating decimal (`37.5`, `3.5`, `7.5`, `1.5`) instead of rounding up to whole integers. Counted dosage forms (tablets, capsules, drops, puffs, patches, suppositories) still round up to whole units.

## Focused clinical & editor comparisons

### Weekday schedules

Each row starts with `1 drop OU BID` on an ophthalmic solution (4 drops per treatment day). The saved dose is 1 drop per eye; written weekdays and start day remain in the directions text.

| Rest of the directions | 2026.08 | PR #7327 | Why |
| --- | ---: | ---: | --- |
| on Mondays and Tuesdays for 10 days starting Monday | — | 16 | Days 1, 2, 8 and 9 |
| on Mondays and Fridays for 11 days starting Monday | — | 12 | Days 1, 5 and 8 |
| on weekdays for 10 days starting Monday | — | 32 | Eight weekdays |
| on weekdays for 10 days starting Friday | — | 24 | Six weekdays |
| on Mondays and Tuesdays for 10 days | — | — | Clarify which day treatment starts (incomplete week) |
| on Mondays and Tuesdays for 14 days | — | 16 | Two complete weeks |
| 5 days per week for 10 days | — | — | Clarify which days and when to start |
| 2 days on 5 days off for 10 days | 8 | 16 | Cycle specifies days 1, 2, 8 and 9 |
| every other day for 9 days | — | 20 | Interval specifies five treatment days |

### Activity and mass

| Tablet strength | Directions | 2026.08 | PR #7327 |
| --- | --- | ---: | ---: |
| 25 mcg | Take 1000 IU daily x 30 days | 30 | — |
| 0.025 mg | Take 1000 IU daily x 30 days | 30 | — |
| 25 mcg | Take 1000 IU (2 tabs) daily x 7 days | 14 | — |
| 1000 IU | Take 1000 IU daily x 30 days | 30 | 30 |
| 25 mcg | Take 25 mcg daily x 30 days | 30 | 30 |

A typed product name never infers an ingredient-specific IU-to-mass conversion; incompatible activity and mass units withhold the quantity for manual review.

### Product edits on a staged card

For `Take 1000 mg BID x 7 days`, release `2026.08` returned `14` for every fresh custom name below. PR #7327 recalculates against the new strength and requires review before issue if a stale heading or generated quantity remains.

| Edit from Metformin 500 mg | Revised dose | Revised quantity | Expected action |
| --- | ---: | ---: | --- |
| Metformin 1000 mg | 1 | 14 | Update the card, saved row and print text together |
| Metformin 750 mg | — | — | Review the strength and enter the intended quantity |
| Metformin (strength removed) | — | — | Require strength for an inferred count (`STRENGTH_UNKNOWN`) |
| Metformin 1000 mg with manually entered 28 | 1 | 28 | Preserve manual quantity and ask for review |

## Complete ledger by decision rule (`decisions.tsv`)

Every row in the 8,657-row answer key whose answer differs from release `2026.08` cites a rule from [`decisions.tsv`](../../src/test/resources/prescript/sig/decisions.tsv). Counts below include every tagged row across all 15 answer-key files.

### Rules that withhold a quantity (`—`) rather than guessing

| Rule ID | Rows | Rule | Why |
| --- | ---: | --- | --- |
| `strength-not-known` | 207 | An amount of drug on a product whose strength is not known on file or in its name gives no quantity (STRENGTH_UNKNOWN), unless the unit count is written explicitly (2 x 500 mg) or the typed product name carries a bare number (Lipitor 20). | Owner decision 5: without a known strength, guessing one unit per dose risks wrong quantities on typed drugs. |
| `form-contradicts` | 178 | Puffs of a tablet, drops of a cream or a tablet to inject give no quantity. | Either the directions or the product is wrong. 2026.08 did not look at the product. |
| `dose-may-change` | 120 | Directions that allow more doses than the regular ones, or plan another dose at an unknown time, give no quantity. If they name the most per day, or an amount to dispense, that is used. Advice that can only lower the use, such as `hold if HR < 60`, changes nothing. | 2026.08 counted the regular doses alone, which is too few when the extra ones are taken. |
| `word-not-understood` | 89 | A word or number inside the directions that CARLOS does not understand gives no quantity, and the card quotes it. After a complete direction, between commas or in brackets an unknown word is taken as a remark. | It may change the dose. 2026.08 skipped such words and took some numbers for the dose: `Take 1 tab 9 BID x 7 days` came to 126. |
| `two-readings` | 84 | If the directions can reasonably be read in two ways that give different quantities, there is none, even if one reading is the usual one. Examples are a second dose "at bedtime" that may be one of the daily doses, two schedules that differ, and `biweekly`. | Project owner, 22 December 2026: vague directions are left blank. A guess that is usually right is still wrong for some patients. |
| `units-not-counted` | 76 | A dose in units (insulin, heparin) gives no quantity and leaves the dose fields empty. A volume beside it is counted (`50 units (0.5 mL)`), and so is an amount that matches one tablet or capsule. | Issue #7335 is open. 2026.08 multiplied the units: `12 units SC QHS x 30 days` came to 360. |
| `belongs-to-something-else` | 56 | The time of an appointment, a blood test, a period of rest or a maximum is not the length or the frequency of the treatment. If the directions name no other, there is no quantity. | 2026.08 borrowed them: `1 tab BID. Rest for 7 days` came to 14. |
| `pharmacy-count-differs` | 40 | If the directions name an amount to dispense and the doses come to another one, there is no quantity. | Only the prescriber knows which of the two is meant. |
| `place-not-clear` | 39 | `Eye(s)`, `right or left ear` or `each affected toe` gives no quantity. | The dose is for each place, and their number is not written. |
| `hourly-by-day` | 36 | `Every 2 hours while awake`, `during the day` or `from 8 am to 8 pm` gives no quantity unless the number of doses per day is written. | Issue #7223: nobody can tell how many doses that is. 2026.08 counted all 24 hours. |
| `days-off-not-clear` | 34 | `On dialysis days`, `on odd days` or `week 3` gives no quantity. | The number of days is not written. |
| `strength-contradicts` | 32 | If the amount cannot be measured out with the product, or the directions name a tablet of another strength than the one on the card, there is no quantity. | Either the directions or the product is wrong. |
| `length-not-clear` | 26 | If two lengths differ, or it is open whether a second part repeats the first, there is no quantity. | 2026.08 used the first length. |
| `no-number-of-units` | 21 | `1 dose` of an inhaler, `2 inches` of ointment, or a strength without a dose gives no quantity. | Nobody can tell how many puffs, grams or tablets that is. 2026.08 multiplied the number. |
| `steps-do-not-add-up` | 18 | If one step of a course has no dose, frequency or length, or two steps are in units that cannot be converted, there is no quantity. | 2026.08 counted the steps it could read. |
| `impossible-number` | 7 | More than a patient can take, such as `1 tab 100 times daily`, gives no quantity. | It is a typing mistake. |
| `maximum-exceeded` | 2 | If the regular doses come to more than the written maximum, or the two cannot be compared, there is no quantity. | Only the prescriber knows which of the two is meant. |
| `shorter-than-interval` | 0 | `Every 2 weeks for 1 week` gives no quantity. | The directions contradict themselves. 2026.08 counted one dose. |

**Representative examples (`2026.08` → `PR #7327`):**

| Rule ID | Product | Directions | 2026.08 | PR #7327 |
| --- | --- | --- | ---: | ---: |
| `strength-not-known` | *(none)* | `2g TID x 7 days` | 21 | — |
| `strength-not-known` | TABLET | `0.5 g BID x 8 days` | 16 | — |
| `form-contradicts` | 500mg · TABLET | `5 mL BID x 7 days` | 70 | — |
| `form-contradicts` | POWDER | `1 tab BID x 7 days` | 14 | — |
| `dose-may-change` | METERED-DOSE AEROSOL | `2 puffs BID + PRN x 30 days` | 120 | — |
| `dose-may-change` | TABLET | `Take 1 tab BID & prn x 7 days` | 14 | — |
| `word-not-understood` | 4 mg · TABLET | `2 4 mg q4h x 3 days` | 36 | — |
| `word-not-understood` | 2 mg · TABLET | `2 xyz po tid x 7 days` | 42 | — |
| `two-readings` | SOLUTION | `1 OD x 7 days` | 7 | — |
| `two-readings` | 100unit/mL · SOLUTION | `1 BID x 7 days` | 14 | — |
| `units-not-counted` | *(none)* | `20IU qhs x 30 days` | 600 | — |
| `units-not-counted` | *(none)* | `1/2IU qhs x 8 days` | 4 | — |
| `belongs-to-something-else` | 500mg · TABLET | `1 tab BID x 5 days of 7` | 10 | — |
| `belongs-to-something-else` | TABLET | `Take 1 tab BID. Rash x 2 weeks` | 28 | — |
| `pharmacy-count-differs` | CIPROFLOXACIN · 500 MG · TABLET | `1 tab bid x 10 days #14` | 20 | — |
| `pharmacy-count-differs` | APO-DOXY-TABS · 100 MG · TABLET | `1 tab BID x 14 days #14` | 28 | — |
| `place-not-clear` | TABLET | `1 OU BID x 7 days` | 14 | — |
| `place-not-clear` | 500mg · TABLET | `1 tab OU BID x 7 days` | 14 | — |
| `hourly-by-day` | DROPS | `1 drop OU q2h awake x 7 days` | 168 | — |
| `hourly-by-day` | TABLET | `Take 1 tab q4h awake x 7 days` | 42 | — |
| `days-off-not-clear` | 90 mg · TABLET | `180 mg BID (d3-6) x 84 days` | 336 | — |
| `days-off-not-clear` | TABLET | `1 tab daily x 2 weeks on/off` | 14 | — |
| `strength-contradicts` | 250 mg · TABLET | `500 mg 2 daily x 30 days` | 60 | — |
| `strength-contradicts` | SOLUTION | `2 g/dose IV Q8H x 7 days` | 42 | — |
| `length-not-clear` | TABLET | `1 tab BID [30 DAYS] x 84 days` | 60 | — |
| `length-not-clear` | TABLET | `Take 1 tab BID 7 days 30 days` | 14 | — |
| `no-number-of-units` | GEL | `1 dose BID x 7 days` | 14 | — |
| `no-number-of-units` | 5 mg · TABLET | `INR: 2.5 daily x 30 days` | 75 | — |
| `steps-do-not-add-up` | *(none)* | `1 tab BID x 7 days then 1 puff BID x 7 days` | 28 | — |
| `steps-do-not-add-up` | *(none)* | `5 mL BID x 7 days then 1 tab daily x 7 days` | 77 | — |
| `impossible-number` | TABLET | `Take 500 BID x 7 days` | 7000 | — |
| `impossible-number` | TABLET | `1 tab daily x 9999999999 days` | 2147483647 | — |
| `maximum-exceeded` | TABLET | `1 tab BID x 7 days then 1 tab daily x 7 days. Maximum 1 tab daily` | 21 | — |
| `maximum-exceeded` | TABLET | `Take 2 tabs QID x 3 days then 1 tab QID x 3 days. Max 4 tabs daily.` | 36 | — |

### Rules that calculate or correct a quantity

| Rule ID | Rows | Rule | Why |
| --- | ---: | --- | --- |
| `steps` | 411 | The steps of a taper, a loading dose and the doses after it, and numbered days are added. The card saves the dose and frequency of the first step with the length of the whole course. | 2026.08 read the first step only and gave no quantity. |
| `frequency-wording` | 328 | Other wordings of a frequency are read, such as `2/day`, `Q8Hours` or `at onset and 6 hours later`. | 2026.08 gave no quantity. |
| `french` | 310 | Directions in French are read by the same rules. | 2026.08 gave no quantity. |
| `dose-wording` | 273 | Other wordings of a dose are read, such as `one-half tablet`, `1 capful (17 g)` or an amount behind the frequency. | 2026.08 gave no quantity or read part of the number. |
| `times-of-the-day` | 230 | Named times are doses: `morning and evening` is two a day, `at 8, 14 and 20 h` three, `with each meal` three. `BID and at bedtime` is three. | 2026.08 gave no quantity for most of them and left out the dose at bedtime. |
| `days-of-the-week` | 196 | Only the days with a dose count: `on weekdays x 4 weeks` is 20 doses, `twice a week x 4 weeks` 8. | 2026.08 gave no quantity, or counted every day. |
| `strength-converts` | 184 | An amount in mg, mcg, g, mEq or units is divided by the strength of the product: 1,000 mg of a 500 mg tablet are two tablets, and 250 mg of a suspension with 250 mg/5 mL are 5 mL. | The quantity is in tablets or millilitres. 2026.08 gave none, or counted the amount as one unit. |
| `cycles` | 170 | Only the days with a dose count: `21 days on, 7 days off x 12 weeks` is 63 doses. A course that is repeated without saying how often counts once. | 2026.08 counted the first course only, or every day. |
| `written-count` | 148 | `1 tab q6h prn, dispense 20 tablets` is 20. If the doses can be counted too, the two have to agree. | The prescriber has written the quantity. |
| `single-dose` | 138 | `Once only`, `now`, `x 3 doses` and `repeat in 2 weeks` are counted as written. | 2026.08 gave no quantity, or took the frequency of a blood test. |
| `name-is-no-dose` | 117 | The product's own name and strength, written in the directions, are not the dose. | 2026.08 took them for the dose (`81 1 tab orally twice a day x 30 days` came to 4,860) or gave no quantity. |
| `length-wording` | 115 | Other wordings of a length are read, such as `x 2 wk`, `x 1 year`, `days 1 to 28` or `dispense 90 day's supply`. | 2026.08 gave no quantity. |
| `different-doses` | 95 | Doses of different size are added: `1 tab in the morning and 2 at bedtime x 28 days` is 84. Dose and frequency stay empty, because one field cannot hold two doses. | 2026.08 saved the first dose and gave no quantity. |
| `up-to-the-maximum` | 100 | As-needed doses with a written daily or course maximum count up to the maximum in whole doses (at most), converting strength doses and mass caps through single-ingredient product strength (`1-2 tabs q4-6h prn, max 8 tabs/day x 5 days` is 40; `1-2 tabs q4-6h prn, do not exceed 3 g/day, x 10 days` of 500 mg tablet is 60). Regular doses above the maximum stay blank. | Owner decision 3: the patient may take up to the written cap, shown as an upper bound. |
| `both-places` | 65 | A dose for each of two places counts twice, and different doses for the two sides are added. A dose "in total" counts once. | 2026.08 knew only some wordings, so that `1 drop in the eyes BID x 7 days` came to 14. |
| `interval-of-days` | 65 | The first dose is on day 1: `every 3 days x 7 days` is three doses. | 2026.08 gave no quantity. |
| `range-at-the-highest` | 57 | `1-2 tabs q4-6h` is two tablets six times a day. | The same rule as in 2026.08, for more wordings. |
| `exact-volume` | 47 | Liquids in mL and weighed topicals/powders in g keep their exact decimal total (`37.5`, `3.5`) rather than rounding up to whole integers; counted units still round up. | Owner decision 7: fractional volumes and weights are measurable as written. |
| `misspelt` | 37 | A word that is one letter away from exactly one dosing word is read as that word. Numbers are never corrected. | 2026.08 gave no quantity or skipped the word. |
| `grams-as-written` | 36 | Grams of a powder in bulk, a cream, an ointment or a gel stay grams. | They are dispensed by weight. 2026.08 counted `17 g daily x 30 days` as 30. |
| `remark-beside` | 19 | A reason, a test, a weight or advice does not change the dose and supplies no number. | 2026.08 took numbers from it (`1 tab for covid 19 daily x 5 days` came to 95) or gave none. |
| `spoons` | 10 | A teaspoon is 5 mL and a tablespoon 15 mL. | Liquids are dispensed by volume. 2026.08 counted spoons. |
| `one-container` | 8 | `Apply 25 mcg/hr every 3 days` on a patch of 25 mcg/hr is one patch each time. The same holds for an enema. | The amount only names the product. |

**Representative examples (`2026.08` → `PR #7327`):**

| Rule ID | Product | Directions | 2026.08 | PR #7327 |
| --- | --- | --- | ---: | ---: |
| `steps` | TABLET | `2 tabs today, 1 tab tomorrow` | — | 3 |
| `steps` | SOLUTION | `Take 5 mL QID x 1 wk, OD x 1 wk` | — | 175 |
| `frequency-wording` | 20 MG · TABLET | `1 tab qd x 7` | — | 7 |
| `frequency-wording` | DROPS | `1 mL OD x 7 days` | — | 7 |
| `french` | 500 mg · TABLET | `1 cp BID x 7 jours` | — | 14 |
| `french` | 20 mg · TABLET | `1 co PO die x 90 jours` | — | 90 |
| `dose-wording` | 60 mg · TABLET | `1T TID X 25 DAYS` | — | 75 |
| `dose-wording` | 40 mg · CAPSULE (DELAYED RELEASE) | `OD 1 cap x 1 mnth` | — | 30 |
| `times-of-the-day` | 30 mg · TABLET | `1 tab hs x30` | — | 30 |
| `times-of-the-day` | ATORVASTATIN · 40 MG · TABLET | `40 mg hs x 1 yr` | — | 365 |
| `days-of-the-week` | 250 mg · TABLET | `1 tab on M, W, F x 4 weeks` | — | 12 |
| `days-of-the-week` | 500mg · TABLET | `1 tab on Mondays x 4 weeks` | — | 4 |
| `strength-converts` | 100 mg/5 mL · SUSPENSION | `120 mg q6h x 48h` | — | 48 |
| `strength-converts` | SULCRATE SUSPENSION PLUS · 1 G / 5 ML · SUSPENSION | `1 g QID x 4 weeks` | — | 560 |
| `cycles` | 40 mg/0.8 mL · INJECTION | `40 mg SC qow x 12 weeks` | — | 4.8 |
| `cycles` | 75 mg · TABLET | `150 mg q3w days 1-3 x 84 days` | — | 24 |
| `written-count` | TABLET | `#30` | — | 30 |
| `written-count` | TABLET | `Qty: 30` | — | 30 |
| `single-dose` | OPHTHALMIC SOLUTION | `1 drop OU stat` | — | 2 |
| `single-dose` | TABLET | `1 tab x 1 dose` | — | 1 |
| `name-is-no-dose` | AMOXICILLIN · 500 MG · CAPSULE | `Amox 500 TID x 7d` | 10500 | 21 |
| `name-is-no-dose` | TAMIFLU · 75 MG · CAPSULE | `tamiflu 75 bid x5d` | 750 | 10 |
| `length-wording` | 25 mg · CAPSULE | `1 cap OD x 3-6 months` | — | 180 |
| `length-wording` | TABLET | `Take 1 tab BID x 2 wk` | — | 28 |
| `different-doses` | TABLET | `Take 1 am and 2 pm x 7 days` | — | 21 |
| `different-doses` | 200 mg · TABLET (EXTENDED-RELEASE) | `2 po qam, 3 po qpm x 6 weeks` | — | 210 |
| `up-to-the-maximum` | TABLET | `1 tab prn, max 3 per day x 7 days` | — | 21 |
| `up-to-the-maximum` | 1 mg · TABLET | `1 tab po q4h prn (max 4/day) x 10 days` | — | 40 |
| `both-places` | SOLUTION | `1 OU BID x 7 days` | 14 | 28 |
| `both-places` | DROPS | `1 AU BID x 7 days` | 14 | 28 |
| `interval-of-days` | TABLET | `Take 1 tab qod x 8 days` | — | 4 |
| `interval-of-days` | 0.0625 mg · TABLET | `1 tab QOD, 8 week supply` | — | 28 |
| `range-at-the-highest` | TABLET | `Take 1-2 am x 7 days` | — | 14 |
| `range-at-the-highest` | TABLET | `1/2-1 tab BID x 7 days` | — | 14 |
| `exact-volume` | *(none)* | `1-1.5mL po OD x 7 days` | 11 | 10.5 |
| `exact-volume` | *(none)* | `Apply 0.5g OD x 7 days` | 4 | 3.5 |
| `misspelt` | SALBUTAMOL NEBULES · 2.5 MG / 2.5 ML · SOLUTION | `1 nebule q6h for 5 dyas` | — | 20 |
| `misspelt` | PANTOLOC · 40 MG · TABLET (ENTERIC-COATED) | `1 tab po dialy x 14 dyas` | — | 14 |
| `grams-as-written` | POWDER | `0.5 g BID x 8 days` | 16 | 8 |
| `grams-as-written` | POWDER | `17 g daily x 14 days` | 14 | 238 |
| `remark-beside` | SUSPENSION | `Age 5. 5 mL BID x 7 days` | — | 70 |
| `remark-beside` | 100 mg · TABLET | `1tab po bid x7d.no refills` | — | 14 |
| `spoons` | 15 mg/5 mL · SYRUP | `2 tsp po q6h x 3 days` | 24 | 120 |
| `spoons` | SYRUP | `1 table spoon BID x 10 days` | 20 | 300 |
| `one-container` | 4g/60ml · ENEMA | `4 g PR qhs x 30 days` | — | 30 |
| `one-container` | 100.0mg/60.0ml · ENEMA | `100 mg PR qhs x 21 days` | — | 21 |

### Rules that change structured fields or save questions without changing quantity

| Rule ID | Rows | Rule | Why |
| --- | ---: | --- | --- |
| `fields-filled` | 471 | The quantity is the same, or there is none, and the card shows a dose, frequency or length that 2026.08 left empty. | The directions say it. |
| `fields-emptied` | 177 | The quantity is the same, or there is none, and a field stays empty that 2026.08 filled. | The value was wrong, or one of two that differ. |
| `fields-changed` | 97 | The quantity is the same, or there is none, and the card shows another dose, frequency or length. | The value in 2026.08 did not agree with the directions. |
| `question-gone` | 28 | Directions that are not for the eyes, or that can be counted now, no longer ask. The card still says why it has no quantity. | The question stopped the save without need. |
| `question-added` | 3 | Directions for the eyes that cannot be counted ask for a clearer wording before they are saved. | Issue #7223. |

**Representative examples (`2026.08` → `PR #7327`):**

| Rule ID | Product | Directions | 2026.08 | PR #7327 |
| --- | --- | --- | ---: | ---: |
| `fields-filled` | CLOPIDOGREL · 75 MG · TABLET | `1 co po die` | — | — |
| `fields-filled` | OPHTHALMIC SOLUTION | `1 drop OU HS` | — | — |
| `fields-emptied` | *(none)* | `Take 3/7 daily` | — | — |
| `fields-emptied` | *(none)* | `Finger stick QID` | — | — |
| `fields-changed` | LAMISIL · 250 MG · TABLET | `6/52 course: 1 tab od` | — | — |
| `fields-changed` | TABLET | `1 tab BID x 14 days q3w` | 28 | 28 |
| `question-gone` | *(none)* | `one\\Q OD OD` | — | — |
| `question-gone` | *(none)* | `0.5 ou (28 drops)` | — | — |
| `question-added` | COMBIGAN · 0.2 % / 0.5 % · SOLUTION | `Combigan 1 gtt ou bid, cont other drops, rpt x 3` | — | — |
| `question-added` | CAPSULE | `times daily one Ou 2/52 2/52 Qty: 30 1-2 o.s. gtt one oU` | — | — |

## Conservative parser gaps (`gap=none`)

In **61** of the 8,657 answer-key rows, the true quantity and arithmetic are retained in the answer key (`quantity` and `working`), while the `gap=none` column records that the current parser conservatively withholds a quantity (`UNREAD_TEXT` or `MAY_CHANGE`) because the direction contains unparsed clinical remarks, conditional clauses, or unfamiliar wording. Never lowering an answer key's true quantity keeps these 61 gaps visible for future parser improvements while preventing unsafe guesses today.

| File | Product | Directions | Key quantity | Parser now |
| --- | --- | --- | ---: | --- |
| `blind-1.tsv` | 100 mg · CAPSULE | `1 cap BID x 10 days; use backup contraception during treatment and for 7 days after` | 20 | — (`UNREAD_TEXT`) |
| `blind-1.tsv` | 30 mg · CAPSULE (DELAYED RELEASE) | `1 cap BID x 14 days, take with amoxicillin 1 g BID and clarithromycin 500 mg BID` | 28 | — (`UNREAD_TEXT`) |
| `blind-2.tsv` | 20 mg · CAPSULE (EXTENDED RELEASE) | `1 cap q am x 30 d, do not crush or chew; may open and sprinkle on 1 tbsp of applesauce` | 30 | — (`UNREAD_TEXT`) |
| `blind-2.tsv` | 10 mg · TABLET | `1 tab weekly x 10 wks, NOT DAILY. Take folic acid on other days.` | 10 | — (`UNREAD_TEXT`) |
| `blind-2.tsv` | 50 mg/1000 mg · TABLET | `1 tab OD x 2 wks. Can ↑ to BID if tolerated` | 14 | — (`UNREAD_TEXT`) |
| `blind-2.tsv` | 300 mg · TABLET | `1 tab od x 90 days. Stop 3 days pre-op, restart when eating normally.` | 90 | — (`UNREAD_TEXT`) |
| `development.tsv` | TABLET | `Take 1 tab BID, may take half if drowsy x 7 days` | 14 | — (`UNREAD_TEXT`) |
| `development.tsv` | TABLET | `1 tab daily x 30 days. Dose was titrated from 30mg/day to 60mg/day` | 30 | — (`UNREAD_TEXT`) |
| `development.tsv` | TABLET | `1 tab BID x 28 days. Do not take for 7 days before surgery` | 56 | — (`UNREAD_TEXT`) |
| `development.tsv` | TABLET | `Take 1 tab BID, may take an antacid if needed x 7 days` | 14 | — (`UNREAD_TEXT`) |
| `development.tsv` | TABLET | `Take 1 tab BID, may have another drink x 7 days` | 14 | — (`UNREAD_TEXT`) |
| `development.tsv` | TABLET | `1 tab BID x 28 days. Do not take ibuprofen for 7 days` | 56 | — (`UNREAD_TEXT`) |
| … | *(49 additional conservative-gap rows across the answer key)* | | | |

## Pre-release clinical safety hardening (#7327)

- **Combination-product daily maximum validation (B1):** Single-strength combination products (for example, `325 mg / 5 mg` acetaminophen/oxycodone tablets, oral liquids, and enemas) now scale every ingredient's strength by the per-dose unit count (`ProductDoseResolver.drugIn`) before `MaximumDoseValidator` evaluates daily and rolling-window limits, ensuring multi-tablet doses cannot under-count acetaminophen or secondary ingredients.
- **Multi-fill end-date protection (`RxUtil.coversAllFills`, B2):** End-date duration-covers-all-fills detection now fails closed on container dispensing units (such as inhalers, bottles, or packs), `Mitte` day-supply entries, `PRN` directions, and bare container counts that cover less than 80% of the recorded course, preventing premature end-date truncation on multi-fill prescriptions.
- **Unchanged issued renewal vs. Favorite policy enforcement (M5):** `StagedSig.CardOrigin` separates `RENEWAL_FROM_ISSUED` from `FAVORITE_TEMPLATE`, so newly staged Favorites always undergo S19 ambiguous-eye and save-blocker validation rather than inheriting the unchanged-issued-renewal exemption.

The [SIG parser guide](../sig-parser.md) describes the architecture, every withholding reason, and how to add new rules or test directions.
