<!-- SPDX-FileCopyrightText: 2026 CARLOS Contributors -->
<!-- SPDX-License-Identifier: AGPL-3.0-or-later -->

# Engineering audit of prescription directions

Keep this file and the [design](sig-interpretation.md) outside the independent reviews.
The R identifiers point to the exact input, product and credits on the [review sheet](sig-review-sheet.md).
A identifies additional constructed checks. The insulin case uses an injection form without
strength. A dash in the product column means no selection. Months count as 30 days here.

SigDesignAuditUnitTest replays every row against the parser. These are observations against
the design, pending independent adjudication. “Ask” means withhold the calculation and permit
manual review. “Clarify before issue” means block. The other rows describe the expected
first fill. No case implies a package conversion. The four observed fields give the legacy
opening dose, route, frequency and duration together, then first fill (≤ indicates a bound),
use and action. Unitless counts refer to the written form. OD in a route means right eye,
whereas OD in frequency means daily. The directions remain essential for later steps.

## Reading limitations

* R13 and R25 apply one daily limit across the treatment. R54 treats a renewal as a
  separate fill. Confirm both assumptions during independent review.
* R19 preserves the pain condition and PRN flag. The reading is still unresolved because
  the ceiling supplies neither a rescue dose nor an interval. A12 has a mandatory start
  and optional repeat. Its single PRN flag alone cannot describe both.
* For R28 and R48 the legacy dose fields describe the daily total or its arithmetic
  average. They do not establish an equal dose at each administration. Use the
  administration bounds and frequency with the original division instructions when
  evaluating downstream representations.
* The product comparison is limited to the generated DrugRef index. A matching ingredient
  cannot establish equivalence of salts, formulation, strength or pack size. An unknown
  heading or absent index cannot confirm a match. Keep typed amounts for review when
  reselecting a product. See [product changes](prescribing-quantity-calculation.md#when-the-product-changes).

## Review cases

| ID | Input | Product | Language, intended reading and disposition | Observed |
| --- | --- | --- | --- | --- |
| R01 | Sheet | — | Mixed / Daily and its negation conflict. Clarify before issue. | 1 7 D / none / SCHEDULED / BLOCK FREQUENCY |
| R02 | Sheet | — | EN / Omit eight weekend doses from 28. Supply 20 tablets. | 1 5 days weekly 4 W / 20 / SCHEDULED / NONE |
| R03 | Sheet | — | FR / The second injection in six months does not settle today's supply. Ask. | 1 / none / SCHEDULED / REVIEW UNREAD_TEXT |
| R04 | Sheet | 100 mg tablets | EN / Three portions of 300 mg daily need individual sizes before enforcing 100 mg per dose. Ask. | 1 TID 10 D / none / SCHEDULED / REVIEW MAXIMUM_UNCLEAR |
| R05 | Sheet | — | Mixed / Anxiety may trigger initiation or each BID dose. Ask before counting. | 1 3 M / none / UNRESOLVED / REVIEW UNREAD_TEXT |
| R06 | Sheet | — | EN / Three capsules then two within eight hours exceed four. Ask. | 3 OD 2 D / none / SCHEDULED / REVIEW OVER_MAXIMUM |
| R07 | Sheet | — | FR / Four 14-day phases give 7 + 14 + 28 + 42 tablets. Opening fields describe only phase one. | 1 every 2 days 56 D / 91 / SCHEDULED / NONE |
| R08 | Sheet | — | EN / Relative stop conflicts with four weeks. Ask for last dose and date. | 1 OD / none / SCHEDULED / REVIEW UNREAD_TEXT |
| R09 | Sheet | — | EN / Truncated maintenance after loading. Ask for amount, timing and end. | — / none / SCHEDULED / REVIEW UNREAD_TEXT |
| R10 | Sheet | — | FR / Eye wash lacks both allocation and volume. Ask. | 2 W / none / SCHEDULED / REVIEW UNREAD_TEXT |
| R11 | Sheet | — | Mixed / Morning and evening are distinct doses. Supply 14 tablets. | 1 BID 7 D / 14 / SCHEDULED / NONE |
| R12 | Sheet | — | FR / Trigger for 90 days of BID tablets unclear. Ask. | 1 BID 3 M / none / UNRESOLVED / REVIEW UNREAD_TEXT |
| R13 | Sheet | — | FR / Assuming a treatment-wide daily limit, four alternate mornings plus nine later capsules fit. Confirm scope clinically. | 1 every 2 days 10 D / 13 / SCHEDULED / NONE |
| R14 | Sheet | — | FR / Concurrent or sequential mornings would both total 42 tablets. Ask for start. | — / none / SCHEDULED / REVIEW UNREAD_TEXT |
| R15 | Sheet | — | FR / A 125 mg heading cannot establish a count unit or ingredient basis. Ask. | 4 W / none / SCHEDULED / REVIEW UNREAD_TEXT |
| R16 | Sheet | Eye drops | EN / Two drops in each eye twice daily give 56 drops. | 2 OU BID 7 D / 56 / SCHEDULED / NONE |
| R17 | Sheet | — | EN / Last-week hold may change the end. Ask before removing seven doses. | 1 4 W / none / SCHEDULED / REVIEW UNREAD_TEXT |
| R18 | Sheet | — | FR / PRN at bedtime may mean one dose or up to 90. Ask. | 1 3 M / none PRN / AS_NEEDED / REVIEW TWO_READINGS |
| R19 | Sheet | — | FR / Pain makes use optional. Preserve PRN and ask for rescue dose and interval. | — / none PRN / UNRESOLVED / REVIEW UNREAD_TEXT |
| R20 | Sheet | — | EN / Which dose is omitted first and for how long? Ask. | 1 4 W / none / SCHEDULED / REVIEW UNREAD_TEXT |
| R21 | Sheet | 100 mg tablets | EN / One 100 mg tablet three times daily gives 30 tablets. | 1 TID 10 D / 30 / SCHEDULED / NONE |
| R22 | Sheet | — | FR / Seven events without a count or measure. Ask. | OD 1 W / none / SCHEDULED / REVIEW NO_DOSE |
| R23 | Sheet | — | Mixed / Restated daily timing gives seven tablets. | 1 OD 7 D / 7 / SCHEDULED / NONE |
| R24 | Sheet | — | EN / Same eight-hour crossing as R06. Ask. | 3 OD 2 D / none / SCHEDULED / REVIEW OVER_MAXIMUM |
| R25 | Sheet | — | FR / As in R13, the postfix four-capsule limit leaves 13 capsules. Confirm scope clinically. | 1 every 2 days 10 D / 13 / SCHEDULED / NONE |
| R26 | Sheet | — | FR / A 500 mg heading alone cannot establish one tablet. Ask. | 7 D / none / SCHEDULED / REVIEW UNREAD_TEXT |
| R27 | Sheet | — | FR / Anxiety initiates scheduled BID use for 90 days. Supply 180 tablets. | 1 BID 3 M / 180 / CONDITIONAL / NONE |
| R28 | Sheet | 100 mg tablets | EN / 300 mg daily gives 30 tablets. Three portions lack individual dose and timing. | 3 OD 10 D / 30 / SCHEDULED / NONE |
| R29 | Sheet | — | EN / Improvement could remove eight doses. Up to 28 tablets, without PRN. | 1 OD 4 W / ≤28 / CONDITIONAL / NONE |
| R30 | Sheet | — | EN / Reference date and final dose conflict with four weeks. Ask. | 1 OD / none / SCHEDULED / REVIEW UNREAD_TEXT |
| R31 | Sheet | — | FR / Even if verified, 0.01 mL per dose is below the measurement threshold. Ask. | TID 1 M / none / SCHEDULED / REVIEW STRENGTH_UNKNOWN |
| R32 | Sheet | — | FR / Distinct slots of 2 + 1 + 2 give 140 tablets. A single dose field cannot express these slots. | 4 W / 140 / SCHEDULED / NONE |
| R33 | Sheet | Eye drops | EN / OD could mean right eye or daily. Clarify before issue. | 2 7 D / none / SCHEDULED / BLOCK OD |
| R34 | Sheet | — | FR / Leading anxiety wording leaves initiation versus per-dose use unclear. Ask. | 1 3 M / none / UNRESOLVED / REVIEW UNREAD_TEXT |
| R35 | Sheet | — | EN / A first-week hold may delay the start. Ask. | 1 4 W / none / SCHEDULED / REVIEW UNREAD_TEXT |
| R36 | Sheet | 100 mg tablets | EN / Explicit 100 mg TID meets the cap. Supply 30 tablets. | 1 TID 10 D / 30 / SCHEDULED / NONE |
| R37 | Sheet | Eye drops | EN / Two drops shared per administration give 28 drops. No mL conversion. | 2 OU BID 7 D / 28 / SCHEDULED / NONE |
| R38 | Sheet | — | EN / Separate calendar dates allow three then two capsules. Supply five. | 3 OD 2 D / 5 / SCHEDULED / NONE |
| R39 | Sheet | — | FR / Three together or separate weekly administrations differ in the partial week. Ask. | 2 M / none / SCHEDULED / REVIEW UNREAD_TEXT |
| R40 | Sheet | — | FR / Per-dose need permits up to 180 tablets, PRN. | 1 BID 3 M / ≤180 PRN / AS_NEEDED / NONE |
| R41 | Sheet | — | EN / Omission parity and interval unclear. Ask. | 1 4 W / none / SCHEDULED / REVIEW UNREAD_TEXT |
| R42 | Sheet | — | FR / Scheduled BID use for 90 days gives 180 tablets. | 1 BID 3 M / 180 / SCHEDULED / NONE |
| R43 | Sheet | — | FR / Moving the symptom to the end does not settle its scope. Ask. | 1 3 M / none / UNRESOLVED / REVIEW UNREAD_TEXT |
| R44 | Sheet | — | EN / Seven days and four weeks conflict. Ask. | 1 OD / none / SCHEDULED / REVIEW LENGTH_UNCLEAR |
| R45 | Sheet | — | FR / Four alternate mornings then nine capsules. All ten days meet the daily limit. | 1 every 2 days 10 D / 13 / SCHEDULED / NONE |
| R46 | Sheet | — | FR / Ten more or ten total days give 15 or 13 tablets. Ask. | 1 / none / SCHEDULED / REVIEW UNREAD_TEXT |
| R47 | Sheet | — | FR / Same explicit whole-treatment limit as R45. Supply 13 capsules. | 1 every 2 days 10 D / 13 / SCHEDULED / NONE |
| R48 | Sheet | 100 mg tablets | EN / 300 mg daily in three unspecified portions gives 30 tablets. Only TID is explicit. | 1 TID 10 D / 30 / SCHEDULED / NONE |
| R49 | Sheet | — | EN / Same calendar dates as R38. Supply five capsules. | 3 OD 2 D / 5 / SCHEDULED / NONE |
| R50 | Sheet | — | FR / Neither timing nor ointment weight follows from application counts. Ask. | 2 / none / SCHEDULED / REVIEW TWO_READINGS |
| R51 | Sheet | — | FR / 60 mL is the bottle label. Daily use gives 21 mL. | 1 OD 3 W / 21mL / SCHEDULED / NONE |
| R52 | Sheet | Insulin | EN / Threshold conditions ten units per SC dose. Ask about supply without inferring pens or volume. | SC OD 7 D / none / CONDITIONAL / REVIEW DOSE_IN_UNITS |
| R53 | Sheet | — | FR / Three then two then eight single tablets through day ten give 13. | 1 TID 10 D / 13 / SCHEDULED / NONE |
| R54 | Sheet | — | FR / Treat renewal as a separate refill. Supply 30 sachets initially. Confirm policy clinically. | 1 QPM 1 M / 30 / SCHEDULED / NONE |
| R55 | Sheet | — | FR / Competing products make the count unreliable. Ask. | 3 M / none / SCHEDULED / REVIEW UNREAD_TEXT |
| R56 | Sheet | 100 mg tablets | EN / Three unspecified portions cannot be checked against 100 mg per dose. Ask. | 3 OD 10 D / none / SCHEDULED / REVIEW MAXIMUM_UNCLEAR |

## Additional examples

| ID | Directions | Product | Language, intended reading and disposition | Observed |
| --- | --- | --- | --- | --- |
| A01 | 1 tab each morning days 1-3. Also 1 at night days 2-4 | — | EN / Add three mornings and three nights. Six tablets over four days. | 1 4 D / 6 / SCHEDULED / NONE |
| A02 | 1 tab each morning days 1-3. 1 at night days 2-4 | — | EN / Addition versus replacement unresolved. Ask. | 1 / none / SCHEDULED / REVIEW UNREAD_TEXT |
| A03 | 1 tab daily days 1-2, rest day 3, repeat this cycle twice more | — | EN / Three two-day courses including the rests give six tablets in nine days. | 1 2 days of 3 9 D / 6 / SCHEDULED / NONE |
| A04 | 1 tab daily days 1-2, repeat this cycle every 3 days | — | EN / No explicit rest or end. Ask. | 1 / none / SCHEDULED / REVIEW UNREAD_TEXT |
| A05 | 1 tab q8h for 36 h, first at start | — | EN / Hours 0, 8, 16, 24 and 32 give five tablets. | 1 q8h 1.5 D / 5 / SCHEDULED / NONE |
| A06 | 1 tab morning and evening for 36 h | — | EN / Missing first clock time changes the slots. Ask. | 1 BID / none / SCHEDULED / REVIEW UNREAD_TEXT |
| A07 | 1 tab Mon and Wed for 10 days starting Monday | — | EN / Days 1, 3, 8 and 10 give four tablets. | 1 2 days weekly 10 D / 4 / SCHEDULED / NONE |
| A08 | 1 tab Mon and Wed for 10 days starting Thursday | — | EN / Days 5 and 7 give two tablets. | 1 2 days weekly 10 D / 2 / SCHEDULED / NONE |
| A09 | 1 tab Mon and Wed for 10 days | — | EN / Weekday anchor changes the count. Ask. | 1 2 days weekly 10 D / none / SCHEDULED / REVIEW DAYS_OFF |
| A10 | 1 tab Mon and Wed for 14 days | — | EN / Two full weeks give four tablets regardless of start. | 1 2 days weekly 14 D / 4 / SCHEDULED / NONE |
| A11 | 1 tablet today, repeat once tomorrow in this fill | — | EN / Two mandatory events supplied now give two tablets. | 1 / 2 / SCHEDULED / NONE |
| A12 | 1 tablet today, repeat once if needed tomorrow | — | EN / Only tomorrow is optional. Bound two tablets. The global PRN flag cannot express the mandatory first dose. | 1 / ≤2 PRN / AS_NEEDED / NONE |
| A13 | 1 tablet today, repeat as directed | — | EN / Unknown repeat count and timing. Ask. | 1 / none / SCHEDULED / REVIEW MAY_CHANGE |
| A14 | 1 tab each morning x 7 days. If dizzy, call | — | EN / Advice leaves seven morning tablets. | 1 QAM 7 D / 7 / SCHEDULED / NONE |
| A15 | 1 tab each morning x 7 days. Hold the day 1 dose if dizzy | — | EN / Conditional omission without catch-up permits up to seven tablets. | 1 QAM 7 D / ≤7 / CONDITIONAL / NONE |
| A16 | 1 tablet after each event for 2 days | — | EN / Unknown event count. Ask. | 1 2 D / none / SCHEDULED / REVIEW NO_FREQUENCY |
| A17 | 1 tablet after each event for 2 days as needed, at most twice per day | — | EN / At most two one-tablet events per day give a four-tablet PRN bound. | 1 BID 2 D / ≤4 PRN / AS_NEEDED / NONE |
| A18 | 1 drop in right eye BID x 7 days. Avoid left eye | Eye drops | EN / Exclusion leaves 14 right-eye drops. | 1 OD BID 7 D / 14 / SCHEDULED / NONE |
| A19 | 1 drop in right eye BID x 7 days. Avoid right eye | Eye drops | EN / Treated and excluded eye coincide. Clarify before issue. | 1 BID 7 D / none / SCHEDULED / BLOCK SEPARATE_EYES |
| A20 | 1 tab daily x 7 days. Pharmacy to call if unavailable | — | EN / Pharmacy advice leaves seven tablets. | 1 OD 7 D / 7 / SCHEDULED / NONE |
| A21 | 1 tab daily x 7 days. Dispense 10 tablets | — | EN / Ten ordered versus seven calculated. Reconcile before issue. | 1 OD 7 D / none / SCHEDULED / BLOCK DISPENSING |
| A22 | 1 drop OU daily x 4 weeks. Stop after the first week | Eye drops | EN / Eye course has two incompatible ends. Clarify before issue. | 1 OU OD / none / SCHEDULED / BLOCK TAPER |
| A23 | 3 capsules day 1 at 22:00 then 2 capsules day 2 at 22:00. Maximum 4 capsules in any 24 hours | — | EN / At exactly 24 hours the previous event falls outside. Supply five capsules. | 3 OD 2 D / 5 / SCHEDULED / NONE |
| A24 | 3 capsules day 1 at 22:00 then 2 capsules day 2 at 06:00. Maximum 4 | — | EN / Missing window. Ask. | 3 OD 2 D / none / SCHEDULED / REVIEW MAXIMUM_UNCLEAR |
| A25 | 1 drop per eye BID x 1 day. Maximum 2 drops per eye per day | Eye drops | EN / Two per eye fit. Supply four drops. | 1 OU BID 1 D / 4 / SCHEDULED / NONE |
| A26 | 1 drop per eye BID x 1 day. Maximum 2 drops per administration | Eye drops | EN / Two per administration fit. Supply four drops. | 1 OU BID 1 D / 4 / SCHEDULED / NONE |
| A27 | 1 drop per eye BID x 1 day. Maximum 2 drops per day | Eye drops | EN / Four drops exceed the daily total. Clarify before issue. | 1 OU BID 1 D / none / SCHEDULED / BLOCK COURSE |
| A28 | 1 tablet daily x 2 days then 2 on day 3. Max 2 tablets per phase | Tablets | EN / Two tablets in each phase give four. | 1 OD 3 D / 4 / SCHEDULED / NONE |
| A29 | 1 tablet daily x 2 days then 2 on day 3. Max 2 tablets per course | Tablets | EN / Four tablets exceed the course cap. Ask. | 1 OD 3 D / none / SCHEDULED / REVIEW OVER_MAXIMUM |
| A30 | 2-3 tablets once daily as needed x 8 days. Maximum 4 tablets in any 7 days | — | EN / Three tablets on days 1 and 8 give a feasible six-tablet PRN bound. | 2-3 OD 8 D / ≤6 PRN / AS_NEEDED / NONE |
| A31 | apply cream BID x 7 days | — | EN / Applications do not imply grams. Ask. | BID 7 D / none / SCHEDULED / REVIEW NO_DOSE |
| A32 | 1/2 tablet each morning and 1 1/2 each evening x 3 days | Tablets | EN / Two tablets per day in unequal portions give six. | 3 D / 6 / SCHEDULED / NONE |
| A33 | 1/2 tablet daily x 3 days | Tablets | EN / Round 1.5 tablets once to two. | 0.5 OD 3 D / 2 / SCHEDULED / NONE |
| A34 | 1,5 mL BID x 3 days | — | Mixed / Six doses of 1.5 mL give 9 mL. | 1.5 BID 3 D / 9mL / SCHEDULED / NONE |
| A35 | 1–2 tablets daily x 7 days | Tablets | EN / Up to 14 tablets without PRN. | 1-2 OD 7 D / ≤14 / SCHEDULED / NONE |
| A36 | 2–1 tablets daily x 7 days | Tablets | EN / Reversed bounds. Clarify before issue. | 2-1 OD 7 D / none / SCHEDULED / BLOCK REVERSED_BOUNDS |
| A37 | 300 mg/day in 3 divided doses x 10 days. Maximum 90 mg per dose | 100 mg tablets | EN / Three portions capped at 90 mg cannot supply 300 mg. Ask. | 3 OD 10 D / none / SCHEDULED / REVIEW MAXIMUM_UNCLEAR |
| A38 | 300 mg/day in 3 divided doses x 10 days. Maximum 150 mg per dose | 100 mg tablets | EN / 150 mg leaves multiple splits. Ask. | 3 OD 10 D / none / SCHEDULED / REVIEW MAXIMUM_UNCLEAR |
| A39 | 300 mg/day divided TID x 10 days. Maximum 90 mg per dose | 100 mg tablets | EN / TID does not resolve the impossible 90 mg cap. Ask. | 1 TID 10 D / none / SCHEDULED / REVIEW MAXIMUM_UNCLEAR |
| A40 | 300 mg/day divided TID x 10 days. Maximum 150 mg per dose | 100 mg tablets | EN / TID does not specify each portion under 150 mg. Ask. | 1 TID 10 D / none / SCHEDULED / REVIEW MAXIMUM_UNCLEAR |
| A41 | 1 tab daily x 2 days, rest day 3, repeat this cycle twice more then 1 tab daily x 5 days | — | EN / Six plus five tablets over 14 days. | 1 14 D / 11 / SCHEDULED / NONE |
| A42 | 1 tab morning x 2 days and 1 tab night x 2 days, rest day 3, repeat this cycle twice more | — | EN / Two tablets on six active days give 12 in nine days. | 1 BID 9 D / 12 / SCHEDULED / NONE |
| A43 | 1 tab morning x 5 days and 1 tab night x 2 days, rest day 3, repeat this cycle twice more | — | EN / The linked durations disagree. Ask. | 1 / none / SCHEDULED / REVIEW UNREAD_TEXT |
| A44 | 1 tab daily x 2 days, 1 day off x 3 cycles then 1 tab daily x 5 days, 2 days off x 2 cycles | — | EN / Two distinct repeat counts give 6 + 10 tablets over 23 days. | 1 23 D / 16 / SCHEDULED / NONE |
| A45 | 1 tablet q4 x 7 days | Tablets | EN / Missing unit after q4. Ask. | 1 7 D / none / SCHEDULED / REVIEW UNREAD_TEXT |
| A46 | 1 tablet q4h x 7 days | Tablets | EN / Six doses daily give 42 tablets. | 1 q4h 7 D / 42 / SCHEDULED / NONE |
| A47 | 1 capsule daily x 7 days then 2 on day 8 | — | EN / Seven single capsules then two on the adjacent day give nine. | 1 OD 8 D / 9 / SCHEDULED / NONE |
| A48 | 1 drop per eye BID x 1 day. Maximum 2 drops in each eye per day | Eye drops | EN / Same as A25. The limit adds no second schedule. | 1 OU BID 1 D / 4 / SCHEDULED / NONE |
| A49 | Maximum 2 gouttes par jour dans chaque œil. 1 drop per eye BID x 1 day | Eye drops | Mixed / Each eye receives two drops. | 1 OU BID 1 D / 4 / SCHEDULED / NONE |
| A50 | 1 drop per eye BID x 1 day. Max 2 drops per day in the left eye | Eye drops | EN / The limit singles out one side. Keep both prescribed eyes and ask about scope. | OU 1 D / none / SCHEDULED / REVIEW UNREAD_TEXT |
| A51 | 1 drop in right eye BID x 1 day. Éviter l’œil gauche. Max 2 drops in each eye per day | Eye drops | Mixed / Left eye excluded. Supply two drops for the right eye. | 1 OD BID 1 D / 2 / SCHEDULED / NONE |
| A52 | 1 drop per eye BID x 1 day. Exclude left eye. Max 2 drops in each eye per day | Eye drops | EN / The prescribed and excluded sites overlap. Clarify before issue. | 1 BID 1 D / none / SCHEDULED / BLOCK SEPARATE_EYES |
| A53 | 1 drop per eye BID PRN x 2 days. Max 1 drop in each eye per day | Eye drops | EN / One optional bilateral dose per day gives at most four drops. | 1 OU BID 2 D / ≤4 PRN / AS_NEEDED / NONE |
| A54 | 1 drop per eye BID x 2 days. Skip the left eye on day 2. Max 2 drops in each eye per day | Eye drops | EN / A time-limited omission changes the count. Ask about the affected doses. | 1 OU 2 D / none / SCHEDULED / REVIEW UNREAD_TEXT |
| A55 | 1 drop per eye BID x 1 day. Max 2 drops in each eye per 12-hour period | Eye drops | EN / A 12-hour limit needs review. Preserve the whole interval. | OU 1 D / none / SCHEDULED / REVIEW UNREAD_TEXT |
