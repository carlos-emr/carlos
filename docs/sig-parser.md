<!--
  SPDX-FileCopyrightText: 2026 CARLOS Contributors
  SPDX-License-Identifier: AGPL-3.0-or-later
-->

# SIG parser guide

CARLOS EMR reads the directions of a prescription, such as “Take 1 tablet twice daily for 7 days”, and works out the dose, the frequency, the length of treatment and the quantity to dispense. The part of CARLOS that does this is the SIG parser. (“SIG” is the pharmacy's word for the directions.)

- [Part 1](#part-1-for-prescribers-and-clinic-staff) is for prescribers and clinic staff: what CARLOS fills in, how it counts, and what to do when it gives no quantity.
- [Part 2](#part-2-for-developers) is for developers: how the code is built, how to use it, and how to teach it a new wording.

**One rule comes before all others: the quantity is right, or there is none.** If directions can reasonably be read in two ways, or hold a word that CARLOS does not understand, the card shows no quantity and says why.

The examples are fictional. They show how CARLOS counts and are not treatment advice. A test runs every example on this page against the parser, so the tables always show what CARLOS does. Unless a table names another product, its examples are for a tablet with no strength on file.

## Part 1. For prescribers and clinic staff

### What happens when you type directions

1. Type the directions in the instructions box of the prescription card, then leave the box.
2. CARLOS fills in what it is sure of: the dose (Min and Max), the method, the route, the frequency, the duration, and whether the drug is taken as needed.
3. If the directions give everything a quantity needs, CARLOS fills in **Qty/Mitte**. If not, a line under the quantity says what is missing or unclear, for example “Quantity not calculated: no length of treatment.”
4. Check the result against what you meant. You can always type another quantity, and you can save without one. The prescription is then printed without a quantity.

Your directions are saved and printed as you typed them. CARLOS reads them; it does not correct them.

The quantity is the number of tablets, millilitres, puffs, drops or other units that the patient uses. It is not the number of bottles, boxes or tubes. If you dispense by the package, enter the number of packages and choose the unit yourself.

### What the directions need

A quantity needs three things. Eye, ear and nose products need a fourth.

| Part | How it can be written |
| --- | --- |
| How much at one time | 1 tab, 1-2 tabs, one and a half tablets, 500 mg, 5 mL, 2 puffs |
| How often | twice daily, BID, q8h, every other day, at bedtime, with meals, on Mon, Wed and Fri |
| For how long | for 7 days, x 2 weeks, x 10/7, x 2/52, x 3/12 |
| Which eye, ear or nostril | in the right eye, in both eyes, OU, in each nostril |

They may stand in any order, in capitals or small letters, in words, digits or the usual abbreviations.

| Directions | Quantity | Working |
| --- | ---: | --- |
| Take 1 tablet twice daily for 7 days | 14 | 2 a day for 7 days |
| Take 1 tab PO BID x 7 days | 14 | the same in abbreviations |
| Take 1 tab x 7 days BID | 14 | the same in another order |
| Take one tablet by mouth 2 (two) times daily for ten days | 20 | a number written twice is one number |
| Take one and a half tablets BID x 10 days | 30 | 1½ × 2 × 10 |
| 1 co bid x 1/52 | 14 | `1/52` is one week |
| Take 1 tab BID x 10/7 | 20 | `10/7` is ten days |
| Take 1 tab BID x 3/12 | 180 | `3/12` is three months, at 30 days each |

### How CARLOS counts

The quantity is the dose, times the number of doses, times the number of eyes, ears or nostrils. CARLOS calculates with exact fractions: counted dosage forms (tablets, capsules, drops, puffs, patches, suppositories) round up once at the end, while measured volumes (`mL`) and weights (`g`) keep their exact terminating decimal (such as `37.5` or `3.5`).

#### Times of the day

| Directions | Quantity | Working |
| --- | ---: | --- |
| Take 1 tab q8h x 5 days | 15 | 3 a day |
| Take 1 tab at 8 am, 2 pm and 8 pm x 10 days | 30 | 3 a day |
| Take 1 tab in the morning and 1 at bedtime x 30 days | 60 | 2 a day |
| Take 1 tab in the morning and 2 at bedtime x 7 days | 21 | 3 tablets a day |
| Take 1 tab with each meal x 7 days | 21 | three meals a day |
| Take 1 tab TID with meals x 7 days | 21 | the meals are the three times |
| Take 1 tab TID and at bedtime x 7 days | 28 | the bedtime dose comes on top |
| Take 1 tab BID (8 am and 8 pm) x 7 days | 14 | the times repeat the BID |
| Take 1 tab BID with food every day x 7 days | 14 | “every day” belongs to the BID |

#### Ranges

A range counts at its highest use, so that the supply lasts.

| Directions | Quantity | Working |
| --- | ---: | --- |
| Take 1-2 tabs q4-6h x 5 days | 60 | 2 tablets, 6 times a day |
| Take 1 or 2 tabs BID x 7-10 days | 40 | 2 tablets, 10 days |
| Take 1 tab 2 to 3 times a day x 7 days | 21 | 3 times a day |
| Take 1 to 3 tabs daily depending on pain x 10 days | 30 | 3 tablets a day |
| Take 1-2 tabs daily x 30 days, start with 1 tab | 60 | still 2 tablets a day at the most |

#### Days without a dose

| Directions | Quantity | Working |
| --- | ---: | --- |
| Take 1 tab every other day x 14 days | 7 | every second day |
| Take 1 tab every 3rd night x 30 days | 10 | every third day |
| Take 1 tab on Mon, Wed and Fri x 4 weeks | 12 | 3 days a week |
| Take 1 tablet every other Monday and every other Wednesday for 8 weeks | 8 | 4 Mondays and 4 Wednesdays |
| Take 1 tablet every other Monday and Wednesday for 8 weeks | none | unclear whether Wednesday also alternates |
| Take 6 tablets once weekly x 4 weeks. NOT DAILY. | 24 | the warning agrees with the weekly schedule |
| Take 1 tab daily, 5 days a week, x 4 weeks | 20 | 5 days a week |
| Take 1 tab q Mon and Thu x 4 weeks | 8 | 2 days a week |
| Take 1 tab weekly, same day each week, x 4 weeks | 4 | once a week |
| Take 1 tab daily, same day each week, x 4 weeks | none | every day, or once a week? |
| Take 1 tab once a week x 12 weeks | 12 | once a week |
| Take 1 tab daily, 21 days on, 7 days off, x 12 weeks | 63 | 21 of every 28 days |
| Take 1 tab BID x 14 days every 21 days for 6 cycles | 168 | 28 tablets in each of 6 cycles |
| Take 1 tab daily x 7 days. Skip on weekends | 5 | 5 of the 7 days |
| Take 1 tab daily x 7 days. Stop after 1 dose | none | the stop conflicts with the written course |

#### Courses tied to a cycle or an event

A day of the cycle says when to start. The length of the course has to be written too.

| Directions | Quantity | Working |
| --- | ---: | --- |
| Take 1 tab daily x 5 days starting on day 3 of the cycle | 5 | one course |
| Take 1 tab daily on days 3 to 7 of the cycle | 5 | days 3, 4, 5, 6 and 7 |
| Take 1 tab daily x 5 days starting on day 3 of the cycle, for 3 cycles | 15 | 5 in each of 3 cycles |
| Take 1 tab daily starting on day 3 of each cycle x 3 months | none | for how many days in each cycle? |
| Take 1 tab BID for 3 days before surgery | 6 | 2 a day for 3 days |
| Take 1 tab BID x 5 days before and 2 days after surgery | none | and on the day itself? |

#### Tapers and courses with several steps

Use “then” to say that the next course replaces the previous one. Two courses joined by “and” can overlap. If both specify morning doses and the relationship is unclear, CARLOS quotes the unresolved words and withholds the quantity. A matching total alone cannot establish when the second course starts.

When an instruction such as “skip every other dose” or “hold the last week” leaves the doses uncertain, the card clears the frequency. A relative stop such as “stop tomorrow” leaves the last treatment day uncertain, so the card clears the duration. These notices withhold the suggestion. A separate conflict between written dispensing counts can still prevent saving.

Write the dose, the frequency and the length of each step. A step takes over what it leaves out from the step before. The card shows the dose of the first step and the length of the whole course.

| Directions | Product | Quantity | Working |
| --- | --- | ---: | --- |
| Take 2 tabs daily x 3 days, then 1 tab daily x 4 days | tablet | 10 | 6 + 4 |
| Take 4 tabs daily x 3 days, then 3 x 3 days, then 2 x 3 days, then 1 x 3 days | tablet | 30 | 12 + 9 + 6 + 3 |
| Take 40 mg daily x 5 days, then decrease by 5 mg every 5 days until finished | tablet, 5 mg | 180 | (8+7+6+5+4+3+2+1) × 5 |
| Week 1: 1 tab daily, week 2: 2 tabs daily | tablet | 21 | 7 + 14 |
| Take 2 tabs today, then 1 tab daily for 4 days | tablet | 6 | 2 + 4 |
| Take 2 tabs stat, then 1 tab BID x 7 days | tablet | 16 | 2 + 14 |
| Start with 2 tabs daily x 7 days, then 1 tab daily x 7 days | tablet | 21 | 14 + 7 |
| Take 3 tabs daily x 5 days, then decrease by 1 tab every 5 days until finished | tablet | 30 | (3+2+1) × 5 |
| Take 1 tab TID x 7 days, then decrease by 1 tab every 7 days until finished | tablet | none | one tablet less a day, or at each dose? |
| Take 15 mL BID x 7 days, then 10 daily x 7 days | syrup | 280 mL | 210 + 70 |
| Take 4 mg daily x 7 days, then 2 daily x 7 days | tablet, 4 mg | none | 2 mg, or two tablets? |
| Take 2 tabs daily x 30 days, start with 1 tab daily x 7 days | tablet | none | in the 30 days, or before them? |

#### Doses that change from day to day

| Directions | Quantity | Working |
| --- | ---: | --- |
| Take 1 tab one day and 2 tabs the next x 30 days | 45 | 15 days of each |
| Take 1 tab daily Mon to Fri and 2 tabs on Sat and Sun x 4 weeks | 36 | 9 tablets a week |

#### As needed

“At most” also applies to a range or a conditional omission without PRN. For example, “1 tablet daily x 4 weeks. If dizzy, skip weekends” gives at most 28 tablets, while “skip weekends” without the condition gives 20. Only the explicitly as-needed case adds the words “as needed”. Confirm the scope of an unclear condition before relying on a count.

A calendar day ends at midnight. A rolling 24-hour limit includes doses from the previous date that are less than 24 hours old. Three capsules at 22:00 and two at 06:00 the following day fit a four-per-day limit and exceed four in any 24 hours. At 22:00 the following day the earlier three no longer count. With missing clock times, a combined upper bound over two adjacent days can establish that the rolling limit is safe. Otherwise CARLOS withholds the quantity.

“As needed” beside a complete schedule does not change the count on its own. If even one dose would exceed a written limit, the card withholds the suggestion even when the directions include a dispense amount. When an as-needed direction writes a daily, weekly, monthly, or course maximum (including a mass or strength cap such as `max 3 g/day` on a single-ingredient tablet), CARLOS converts the cap through the product strength, counts in whole doses up to the tightest written limit, and shows the card notice “At most N (as needed).” (`atMost`).

| Directions | Quantity | Working |
| --- | ---: | --- |
| Take 1 tab BID prn x 7 days | 14 | the schedule is complete |
| Take 1 tab q6h PRN x 7 days max 10 tablets per course | 10 | “per course” covers one complete course with a known length in whole days |
| Take 1 tab q6h PRN x 7 days max 10 tablets | none | the maximum has no stated period |
| Take 1 tab prn, max 3 per day, x 10 days | 30 | the most in 10 days |
| Take 1 tab prn, max BID, x 10 days | 20 | twice a day at most |
| Take 1 tab after each loose stool, max 6 per day, x 3 days | 18 | the most in 3 days |
| Take 1 tab prn x 7 days | none | nothing says how many a day |
| Take 1 tab TID or less often x 7 days | 21 | the most that is taken |
| Take 1-2 tabs q4h prn, max 8 tabs per day, x 5 days | 40 | as-needed use is capped at 8 a day |
| Take 2-3 tabs daily PRN max 2 tabs/day, max 5 tabs/week x 7 days | 4 | the daily limit allows only 2 tablets at a time, so only two doses fit in the week |
| Take 1 tablet every 4 hours as needed on Monday, Wednesday and Friday for 2 weeks, max 4 tablets per day | 24 | 6 treatment days, at most 4 tablets on each |

#### Eyes, ears and nostrils

| Directions | Product | Quantity | Working |
| --- | --- | ---: | --- |
| 1 drop in the right eye BID x 7 days | eye drops | 14 | one eye |
| 1 drop per eye BID x 1 day. Maximum 2 drops in each eye per day | eye drops | 4 | each eye receives two drops |
| 1 drop per eye BID x 1 day. Maximum 2 drops per day | eye drops | none | the shared limit conflicts with the four scheduled drops |
| 1 drop per eye BID x 1 day. Exclude left eye | eye drops | none | the prescribed sites conflict |
| 1 drop in both eyes BID x 7 days | eye drops | 28 | one drop in each eye |
| 1 drop OU BID x 7 days | eye drops | 28 | `OU` is both eyes |
| 2 drops split between both eyes BID x 7 days | eye drops | 28 | a shared amount, counted once |
| 1 drop in the right eye and 2 drops in the left eye BID x 7 days | eye drops | 42 | 3 drops, twice a day |
| 1 drop in the affected eye QID x 7 days | eye drops | 28 | one eye |
| 1 drop BID x 7 days | eye drops | 14 | no eye is named: counted as one |
| 1 drop BID 7 days left eye | eye drops | 14 | the length is read without “x” or “for” |
| 1 drop in the affected eye(s) QID x 7 days | eye drops | none | one eye or two |
| 4 drops in the left ear QID x 7 days | ear drops | 112 | one ear |
| 2 sprays in each nostril daily x 30 days | nasal spray | 120 | 2 sprays in 2 nostrils |
| 1 cm ribbon in the lower lid of both eyes QID x 5 days | eye ointment | 40 | ribbons, not centimetres |

Ophthalmic solutions, suspensions, emulsions, and gel-forming solutions count in drops (`Drops`), and are recognized both from the dosage form and from split catalog route/ATC hints (such as WHO ATC `S01*`). Ophthalmic ointments accept ribbons/applications (not drops); bimodal ophthalmic gels accept either drops or ribbons and fail closed without guessing a unit on redraw. Drops are never converted to millilitres or bottles because real drop volume varies by dropper tip, formulation viscosity, and instillation angle.

#### Doses in milligrams, millilitres and grams

CARLOS turns an amount of drug into tablets or millilitres with the strength of the product.

| Directions | Product | Quantity | Working |
| --- | --- | ---: | --- |
| Take 500 mg BID x 7 days | tablet, 250 mg | 28 | 2 tablets a dose |
| Take 50 mg BID x 7 days | tablet, 100 mg | 7 | half a tablet a dose |
| Take 500 mg BID x 7 days | suspension, 250 mg/5 mL | 140 mL | 10 mL a dose |
| Take 5 mL TID x 10 days | suspension, 250 mg/5 mL | 150 mL | |
| Take 1 tsp TID x 10 days | syrup | 150 mL | a teaspoon is 5 mL |
| Take 500 mg (1 tablet) BID x 7 days | tablet | 14 | the tablets are counted |
| Take 1 tab (65 mg elemental iron) daily x 30 days | tablet, 300 mg | 30 | the same |
| Take 150 mg elemental iron daily x 30 days | capsule, 150 mg | none | is 150 mg on the label the iron or its salt? |
| Take 17 g daily x 30 days | powder, 100 % | 510 g | |
| Apply 2 g BID x 14 days | gel | 56 g | |
| Take 500 mg BID x 7 days | tablet | none | no strength on file: see below |
| Take 500 mg BID x 7 days | tablet, 300 mg | none | 500 mg is no usual part of 300 mg tablets |
| Take 500/125 mg BID x 7 days | tablet, 500 mg/125 mg | 14 | both amounts are those of the tablet |
| Take 10 mg daily x 7 days | capsule, 5/10 mg | 7 | each capsule contains 5 mg of one ingredient and 10 mg of another |
| Take 500 mg/tab (2 tabs) BID x 7 days | tablet, 250 mg | none | the stated strength per tablet disagrees with the product |
| Take 1 tab 50/500 mg BID x 7 days | tablet, 50 mg/1000 mg | none | that is another tablet |
| Take 500 mg BID x 7 days | suspension, 250 mg | none | 250 mg in how many mL? |
| Take 10 mL (500 mg) BID x 7 days | suspension, 250 mg | 140 mL | the millilitres are written |
| Take 1/2 daily x 30 days | tablet, 5 mg | 15 | half a tablet |
| Take 2.5 daily x 30 days | tablet, 5 mg | none | 2.5 mg, or two and a half tablets? |
| Take 0.125 daily x 30 days | tablet, 0.125 mg | none | nobody takes an eighth of a tablet |
| Take 10 daily x 30 days | tablet, 20 mg | none | 10 mg, or ten tablets? |
| Take 2 (500 mg) BID x 7 days | tablet, 250 mg | 28 | two tablets hold 500 mg |

Always write the unit. A number without one counts tablets, unless it may as well be an amount of the drug.

If no strength is on file or in the name of a drug you typed in, CARLOS withholds the quantity (`STRENGTH_UNKNOWN`) rather than guessing one tablet per dose, unless the directions explicitly state the unit count (for example `Take 2 x 500 mg` or `Take 500 mg (1 tablet)`).

#### Sums, totals and tablets of another strength

A sum beside the dose has to add up. If the patient takes tablets of another strength with these, only the tablets of this prescription are counted.

| Directions | Product | Quantity | Working |
| --- | --- | ---: | --- |
| Take 2 tabs (2 x 250 mg = 500 mg) BID x 7 days | tablet, 250 mg | 28 | the sum is right |
| Take 2 tabs (500 mg total) BID x 7 days | tablet, 250 mg | 28 | the same |
| Take 2 tabs (750 mg) BID x 7 days | tablet, 250 mg | none | two tablets hold 500 mg |
| Take 2 tabs BID (200 mg/day) x 30 days | tablet, 50 mg | 120 | the total of the day is right |
| Take 1 tab with 25 mg tab for a total of 75 mg daily x 30 days | tablet, 50 mg | 30 | the 50 mg tablets |
| Take 1 tab (total dose 75 mg) daily x 30 days | tablet, 50 mg | 30 | the rest comes from another prescription |
| Take 1 tab with 25 mg tab to equal 100 mg daily x 30 days | tablet, 50 mg | none | 50 and 25 do not make 100 |
| Take 1 tab with 1000 mg acetaminophen TID x 5 days | tablet, 400 mg | 15 | the other drug is not counted |

#### A daily amount in divided doses

Write “a day” or “/day” when the amount is for the whole day. The card can calculate supply from that total. Write each dose explicitly if you need a per-dose limit checked. “300 mg/day divided TID” gives no individual amounts to check against “maximum 100 mg per dose”. “100 mg TID” does.

| Directions | Product | Quantity | Working |
| --- | --- | ---: | --- |
| Take 300 mg/day divided BID x 10 days | capsule, 150 mg | 20 | 300 mg a day, 2 capsules daily |
| Take 300 mg/day in 3 divided doses x 10 days | tablet, 100 mg | 30 | 3 tablets a day |
| Take 6 tabs daily in divided doses BID x 10 days | tablet | 60 | 6 tablets a day |
| Take 4 tabs daily divided morning and bedtime x 7 days | tablet | 28 | 4 tablets a day |
| Take 3 tabs daily divided BID x 7 days | tablet | 21 | 3 tablets a day, however they are shared out |
| Take 3 tabs per day in 3 doses x 10 days | tablet | 30 | 3 tablets daily across 3 doses |
| Take 300 mg divided BID x 10 days | capsule, 150 mg | none | 300 mg a day, or each time? |

#### Creams, patches, inhalers and suppositories

A cream has no countable dose unless you write one. Write the size of the tube for the pharmacy, and that is the quantity.

| Directions | Product | Quantity | Working |
| --- | --- | ---: | --- |
| Apply thin layer BID x 14 days | cream | none | how much is a thin layer? |
| Apply thin layer BID x 14 days, 30 g | cream | 30 g | the size of the tube |
| Apply BID x 2 weeks then daily x 2 weeks, 60 g | cream | 60 g | the same |
| Apply 1 pump to each arm daily x 30 days | gel | 60 | pumps |
| Apply 1 patch q72h x 30 days | patch | 10 | |
| Apply 25 mcg/hr every 3 days x 30 days | patch, 25 mcg/24 hr | none | the label gives the amount released over 24 hours |
| Apply patch daily, on at 8 am, off at 8 pm, x 30 days | patch | 30 | one patch a day |
| 2 puffs BID x 30 days | inhaler | 120 | puffs, not inhalers |
| Insert 1 supp PR qhs x 6 days | suppository | 6 | |

#### Injections, ampoules and pens

Ampoules, vials, syringes, pens and injections are counted as they are written, not as packages or millilitres.

| Directions | Product | Quantity | Working |
| --- | --- | ---: | --- |
| Inject 1 syringe SC every 2 weeks x 12 weeks | solution | 6 | |
| 1 injection IM monthly x 3 months | solution | 3 | |
| 1 ampoule (300 mg) BID x 28 days | solution, 300 mg/5 mL | 56 | one ampoule holds 300 mg |
| Inject 1 ampoule daily x 2 days then 300 mg daily x 3 days | solution, 300 mg/5 mL | none | the first step counts ampoules and the second measures mL |
| Inject 300 mg daily x 3 days then 5 mL daily x 2 days | solution, 300 mg/5 mL | 25 mL | both steps measure 5 mL a day |
| 1 pen (80 mg) SC every 2 weeks x 12 weeks | solution, 40 mg/0.4 mL | none | one pen holds 40 mg |

#### Single doses, doses around a procedure, and dose series

Each moment that the directions name is one dose. Such a dose is not taken every day, so CARLOS leaves the frequency empty.

| Directions | Product | Quantity | Working |
| --- | --- | ---: | --- |
| Take 1 tab now | tablet | 1 | one dose |
| Take 1 tab once within 72 hours of unprotected intercourse | tablet | 1 | one dose |
| Take 4 tabs 1 hour before the dental appointment | tablet | 4 | one dose |
| Take 1 tab the night before and the morning of surgery | tablet | 2 | two doses |
| Take 1 tab 13, 7 and 1 hours before the CT scan | tablet | 3 | three doses |
| Take 1 tab BID x 5 days, then 1 tab the morning of surgery | tablet | 11 | 10 + 1 |
| Take 1 tab BID x 5 days, 1 tab the morning of surgery | tablet | none | one of the ten, or one more? |
| Take 1 tab 1 hour before each flight | tablet | none | how many flights? |
| Take 1 tab 1 hour before chemo | tablet | none | how many treatments? |
| 1 mL IM at 0, 2 and 6 months | suspension | 3 mL | three doses |
| 1 mL IM now, then at 1 and 6 months | suspension | 3 mL | three doses |
| Take 4 tabs at 0, 8, 24, 36, 48 and 60 hours | tablet | 24 | six doses |

A dose with a time of its own is counted. A dose that is taken only when it is needed leaves the total open.

| Directions | Quantity | Working |
| --- | ---: | --- |
| Take 1 tab now, another in 12 hours | 2 | two doses |
| Take 1 tab now, repeat in 12 hours | 2 | the same |
| Take 1 tab now, take another tab if needed | none | one tablet or two? |
| Take 1 tab now, repeat q4h prn | none | nobody knows how many |
| Take 1 tab BID x 7 days. If pain persists, take another tab | none | nobody knows how often |
| Take 1 tab at bedtime x 14 days, may repeat once | none | on how many nights? |
| Take 1 tab BID x 7 days, second dose at 2 pm | 14 | one of the two daily doses |

#### An amount you write for the pharmacy

“Mitte”, “Disp”, “Dispense”, “Qty” and “#” give the quantity themselves. If the directions also say how much is used, CARLOS compares the two.

| Directions | Quantity | Working |
| --- | ---: | --- |
| Take 1 tab BID. Mitte 60 | 60 | as written |
| Take 1 tab BID. QS 30 days | 60 | enough for 30 days |
| As directed. Disp 30 | 30 | as written |
| Take 1 tab at bedtime prn, 10 tabs only | 10 | as written |
| Take 1 tab at onset, may repeat in 2 hours, max 2 per day. Disp 9 | 9 | how often is open, the count is not |
| Take 1 tab BID x 7 days. Mitte 14 | 14 | both agree |
| Take 1 tab BID x 7 days. Dispense 20 tablets | none | 14 or 20? Correct one of them |
| Take 1 tab BID x 7 days, 1 box | 14 | the doses are counted: nothing says how many a box holds |
| Take 1 tab BID, 8 tabs | none | too few to be the supply for sure. Write “Mitte 8” |

#### Notes, reasons and advice

Reasons, warnings, monitoring and appointments do not change the quantity.

| Directions | Quantity | Working |
| --- | ---: | --- |
| Take 1 tab BID x 7 days for infection. Avoid alcohol. Follow up in 2 weeks | 14 | |
| Take 1 tab daily x 7 days. Check blood pressure 2-3 times daily | 7 | the 2-3 times are about blood pressure |
| Take 1 tab daily x 30 days. Hold if HR < 60 | 30 | counted as written |
| Take 1 tablet daily x 4 weeks. Skip every other dose | none | which dose is skipped first? |
| Take 1 tablet daily x 4 weeks. Hold the last week | none | confirm the treatment window |
| Take 1 tablet daily x 4 weeks. Stop tomorrow | none | confirm the last dose |
| Take 1 tablet daily x 4 weeks. Stop tomorrow if dizzy | 28 | the full course remains possible |
| Take 1 tab BID x 30 days. Reduce to 1/2 tab BID if drowsy | 60 | counted as written |
| Take 2 tabs BID (may decrease to 1 tab BID) x 30 days | 120 | counted at the larger dose |
| Take 1 tab daily x 7 days, including weekends | 7 | every day |
| Take 1 tab BID x 30 days, may increase as tolerated | none | it may take more tablets |
| Take 1 tab BID x 30 days. Follow up in 2 weeks to titrate | 60 | another dose needs another prescription |
| Take 1 tab BID x 7 days, repeat x 2 | 14 | the repeats are refills |
| Take 1 tab daily 30 minutes before breakfast and other medications x 30 days | 30 | the other drugs are not counted |

#### Typing errors

A misspelt dosing word is read when only one word can be meant. A misspelt number is never guessed at.

| Directions | Quantity | Working |
| --- | ---: | --- |
| Take 1 tabelt dialy x 4 weks | 28 | tablet, daily, weeks |
| Take 1 tab 9 BID x 7 days | none | nothing explains the 9 |

#### French

CARLOS knows the common French dosing words. It gives a quantity only when it knows every word after the dose, so that a change of dose (“augmenter”) or a condition is never missed. The name of the drug in front of the dose may be anything.

| Directions | Product | Quantity | Working |
| --- | --- | ---: | --- |
| Prendre 1 comprimé 2 fois par jour pendant 7 jours | tablet | 14 | |
| 1 co die x 30 jours | tablet | 30 | |
| Prendre 2 comprimés le matin et 1 au coucher pendant 10 jours | tablet | 30 | 3 a day |
| 1 co au besoin, max 4 par jour, x 5 jours | tablet | 20 | the most in 5 days |
| Instiller 1 goutte dans chaque œil 4 fois par jour pendant 7 jours | eye drops | 56 | both eyes |
| 1 goutte dans l'œil gauche BID x 7 jours | eye drops | 14 | one eye |
| 1 co BID x 7 jours, augmenter à 2 co | tablet | none | “augmenter” is not known |
| 1 bouffée BID x 30 jours, rincer la bouche | inhaler | none | “rincer” is not known |

### When there is no quantity

The card always says why. None of these messages stops you from saving. Either correct the directions and leave the box again, or type the quantity yourself.

| Message, after “Quantity not calculated:” | Directions | Product | Quantity | What to do |
| --- | --- | --- | --- | --- |
| no clear dose. | Apply BID x 14 days | cream | none | Write the amount for each dose, or the tube size for the pharmacy. |
| no clear frequency. | Take 1 tab x 7 days | tablet | none | Write how often. |
| no length of treatment. | Take 1 tab BID | tablet | none | Write the length, or the count for the pharmacy (“Mitte 60”). |
| “9” was not understood. | Take 1 tab 9 BID x 7 days | tablet | none | Correct or remove the words that the card names. |
| the instructions can be read in two ways. | Take 1 tab BID, TID x 7 days | tablet | none | Say which one you mean. |
| the dose may change or be repeated. | Take 1 tab BID, may repeat once x 7 days | tablet | none | Decide how many extra doses to supply and type the quantity. |
| doses exceed the written maximum. | Take 1 tab q6h x 7 days, max 2 per day | tablet | none | Correct the schedule or the maximum. |
| the written maximum cannot be compared with the doses. | Take 1 tab BID x 7 days, max 10 mL daily | tablet | none | Write the maximum in the unit of the dose. |
| length of treatment is not clear. | Take 1 tab daily x 7 days for 2 weeks | tablet | none | Write one length. |
| the time between doses is longer than the treatment. | Take 1 tab weekly x 3 days | tablet | none | Check the length. |
| days without a dose cannot be counted. | Take 1 tab daily, not on dialysis days, x 7 days | tablet | none | Name the weekdays, or type the quantity. |
| number of sites to treat is not clear. | 1 drop in the eye(s) BID x 7 days | eye drops | none | Name the eye, ear or nostril. |
| dose does not match the product strength. | Take 500 mg BID x 7 days | tablet, 300 mg | none | Check the product and the dose. |
| a unit or route does not match the dosage form. | Take 5 mL BID x 7 days | tablet | none | Check the product and the unit. |
| product strength is not known. | Take 100-200 mg BID x 7 days | tablet | none | Write the dose in tablets or mL. |
| doses are in different units and cannot be added up. | 1 tab BID x 7 days then 1 puff BID x 7 days | no product | none | Prescribe the products separately. |
| dose is written in units. | Inject 12 units SC QHS x 30 days | no product | none | Enter pens, vials or mL. |
| the amount is unusually large. | Take 400 tabs daily x 5 days | tablet | none | Check the number. |
| one step has no dose, frequency or length. | Take 1 tab daily x 7 days then 1 tab BID | tablet | none | Complete the step. |
| the written amount to dispense does not match the doses. | Take 1 tab BID x 7 days. Dispense 20 tablets | tablet | none | Correct the count or the course. |

Two more messages have no example here: “instructions too long to read.” appears for directions of more than 8,000 characters, and “instructions not fully understood.” when none of the others fits.

### Directions that are left blank on purpose

Some directions look countable and still have two reasonable meanings, or a total that nobody can know. By project decision these stay blank. Each one has a clear wording that is counted.

| Directions | Quantity | Why |
| --- | --- | --- |
| Take BID, 1 tab at bedtime x 7 days | none | two a day, or three? |
| Take 1 tab TID and at bedtime x 7 days | 28 | clear: four a day |
| Take 1 tab BID at bedtime x 7 days | none | twice a day, or once at bedtime? |
| AM 1 tab, PM x 30 days | none | is there a dose in the evening, and how much? |
| Take 1 tab in the AM and PM x 30 days | 60 | clear: two a day |
| Take 1 tab biweekly x 8 weeks | none | twice a week, or every two weeks? |
| Take 1 tab BIW x 8 weeks | none | the same |
| Take 1 tab twice a week x 8 weeks | 16 | clear |
| Take 1 tab BID, increase as tolerated x 30 days | none | nobody knows when or by how much |
| Take 1 tab BID x 30 days. Reduce to daily when better | none | the length at the lower dose is open |
| Take 1 tab BID x 7 days or longer | none | the length is open |
| Take 1 tab daily for at least 30 days | none | the same |
| Take 1 tab BID x 7 days, 2 tabs daily x 7 days | none | a second week, or the same week said again? |
| Take 1 tab BID x 7 days, then 2 tabs daily x 7 days | 28 | clear: “then” makes it a second week |
| Take 1 tab BID or 2 tabs daily x 7 days | none | one or the other |
| Take 1 tab BID or as needed x 7 days | none | twice a day, or only when needed? |
| Take 1 tab BID or if in pain x 7 days | none | the same |
| Take 1 tab BID as needed x 7 days | 14 | clear |
| Take 1 tab BID until clear for 14 days | none | 14 days of treatment, or 14 clear days? |
| Take 1 tab q4h while awake x 7 days | none | depends on how long the patient sleeps |
| Take 1 tab daily x 30 | 30 | 30 days, which is also 30 tablets |
| Take 2 tabs daily x 30 | none | 30 days or 30 tablets? |

These also give no quantity, because the number depends on something the directions do not hold: doses by body weight without the amount itself (“15 mg/kg/day”), doses in units of insulin, an end date (“until January 5”), and changes that follow a result or the patient's response.

### Questions you have to answer before saving

For eye directions a wrong eye or a wrong number of drops can do harm. If such directions are unclear, the card asks a question and the prescription cannot be saved until the directions are clear. Typing a quantity does not answer the question.

| Directions | Product | Quantity | Question |
| --- | --- | --- | --- |
| 1 drop OD x 7 days | eye drops | none | OD can mean right eye or once daily. Write the intended site and frequency before calculating the quantity. |
| 1 drop OU BID TID x 7 days | eye drops | none | Write one supported administration frequency for each dosing step. |
| 1 drop OU BID x 7 days for 2 weeks | eye drops | none | Write the dose, frequency and duration for every dosing step before calculating the quantity. |
| 1 drop OU BID x 7 days (14 drops total) | eye drops | none | Check that the total drop count agrees with the dose and course duration. |

For any product, if the same dose has conflicting frequencies, write one frequency for each step. In “1 tablet OD BID”, once daily and twice daily conflict. The card also checks for reversed dose ranges and conflicting dispensing counts.

| Directions | Quantity | Question |
| --- | --- | --- |
| Take 1 tab OD BID x 7 days | none | Write one supported administration frequency for each dosing step. |
| Take 6 tablets once daily x 4 weeks. NOT DAILY. | none | Write one supported administration frequency for each dosing step. |
| Take 1 tab BID TID x 7 days | none | Write one supported administration frequency for each dosing step. |
| Take 2-1 tabs BID x 7 days | none | The entered maximum dose is below the minimum. Review the written range. |
| Take 1 tab BID x 7 days. Dispense 20 tablets | none | Check the written dispensing quantity against the dose and course duration. |

### A quantity you typed yourself

If you clear a displayed quantity or type zero, editing the directions preserves your choice. If CARLOS cleared the field because it could not count the doses, it can suggest a quantity again when the directions become clear.

- A quantity that you typed — or a carried quantity from a favourite or earlier prescription that disagreed with its old directions — is kept when changed directions calculate a different number, and the card shows “Check the quantity: the directions come to …”. If the changed directions cannot be counted, your number stays and the card says “Check the quantity, not calculated: …”.
- A carried renewal whose old quantity matched its old directions is updated when new directions calculate a different count (with “Quantity updated (was …).”), and is emptied or reset to your default when new directions cannot be counted.
- A number that CARLOS had calculated is removed when the directions can no longer be counted. It is never left behind without a word.
- If only the length of treatment is missing, your default quantity is used, and the card says so.
- If you typed a dispensing unit, such as “2 boxes”, the quantity is yours and CARLOS does not change it.

### Tips for directions that are always read

- Put the dose, the frequency and the length first. Put monitoring, warnings and appointments in sentences of their own.
- Join the steps of a course with “then”, and give every step its length.
- Write “right eye”, “left eye” or “both eyes”. On eye drops, `OD` can also mean once daily.
- Write “twice a week” or “every two weeks”, never “biweekly”.
- For as-needed drugs, add the most that may be taken in a day.
- For creams, add the size of the tube: “Disp 30 g”.
- One prescription, one drug. Directions for a second drug belong on its own card.

### Abbreviations

| Abbreviation | Meaning | Directions | Product | Quantity |
| --- | --- | --- | --- | ---: |
| OD, QD, daily, die | once a day | Take 1 tab OD x 10 days | tablet | 10 |
| BID, BD | twice a day | Take 1 tab BD x 10 days | tablet | 20 |
| TID, TDS | three times a day | Take 1 tab TDS x 10 days | tablet | 30 |
| QID, QDS | four times a day | Take 1 tab QDS x 10 days | tablet | 40 |
| QAM, OM, mane | in the morning | Take 1 tab QAM x 10 days | tablet | 10 |
| QPM | in the evening | Take 1 tab QPM x 10 days | tablet | 10 |
| QHS, HS, nocte | at bedtime | Take 1 tab nocte x 10 days | tablet | 10 |
| q4h, q6h, q8h, q12h | every so many hours | Take 1 tab q12h x 10 days | tablet | 20 |
| QOD, q2d | every other day | Take 1 tab QOD x 10 days | tablet | 5 |
| qweekly, q1w | once a week | Take 1 tab q1w x 4 weeks | tablet | 4 |
| AC, PC, CC | before, after, with meals | Take 1 tab TID AC x 10 days | tablet | 30 |
| PRN | as needed | Take 1 tab BID PRN x 10 days | tablet | 20 |
| stat | now, one dose | Take 1 tab stat | tablet | 1 |
| PO, SL, PR, PV, IM, SC, IV | the route | Take 1 tab PO BID x 10 days | tablet | 20 |
| OU, OS, OD | both eyes, left eye, right eye | 1 drop OS QID x 7 days | eye drops | 28 |
| AU, AS, AD | both ears, left ear, right ear | 1 drop AU BID x 7 days | ear drops | 28 |
| tab, cap, co, supp, gtt | the unit | 1 cap TID x 5 days | capsule | 15 |
| mitte, disp, qty, # | to dispense | Take 1 tab BID, #60 | tablet | 60 |
| 10/7, 2/52, 3/12 | days, weeks, months | Take 1 tab OD x 3/12 | tablet | 90 |
| d, wk, mo | days, weeks, months | Take 1 tab OD x 2 wk | tablet | 14 |

On a tablet, `OD` is once daily, and `OS` is by mouth (Latin *per os*).

The guide [Checking prescription quantities](rx/prescribing-quantities.md) shows how to review these numbers on the prescription card.

## Part 2. For developers

For proposed rules and unscored cases, see [Which dose does a phrase modify?](rx/sig-interpretation.md). Keep these design examples separate from the tested behaviour on this page.

### Where things are

| What | Where |
| --- | --- |
| The parser | `src/main/java/io/github/carlos_emr/carlos/prescript/sig/`, described in its `package-info.java` |
| The way in for the rest of CARLOS | `prescript/util/RxUtil.java`; a test makes sure that nothing else calls `SigParser`, `SigDispense`, or `DispenseCountParser` |
| What the card and editor do with an answer | `prescript/data/StagedSig.java`, and `prescript/pageUtil/StagedSigCalculator.java`, `StagedSigNoticeFormatter.java`, `LegacySigPreviewService.java`, and `RxWriteScript2Action.java` |
| Browser card and retired full-page editor scripts | `src/main/webapp/share/javascript/rx-sig-card.js` and `rx-legacy-sig.js` |
| The messages on the card | `src/main/resources/oscarResources_*.properties`, keys `WriteScript.noQuantity.*` and `WriteScript.quantityNotice.*` |
| The tests | `src/test/java/io/github/carlos_emr/carlos/prescript/sig/` |
| The answer key and the recorded answers | `src/test/resources/prescript/sig/`, described in its `README.md` |
| What changed against release 2026.08 | [`rx/sig-parser-behaviour-changes.md`](rx/sig-parser-behaviour-changes.md) |
| From the card to the database and back | [`rx/prescribing-quantity-calculation.md`](rx/prescribing-quantity-calculation.md) |

### Trying it out

The package uses only the JDK. Run `mvn compile` to generate the offline product-name index as well as the classes. Keep `prescript/sig/drugref-names.tsv` on the classpath when moving the compiled parser. [GenerateSigCatalogue.java](../scripts/build/GenerateSigCatalogue.java) reads the bundled DrugRef data at build time. Rebuild the WAR when refreshing the snapshot. No patient text goes to DrugRef during parsing.

```text
$ jshell --class-path target/classes
jshell> import io.github.carlos_emr.carlos.prescript.sig.*
jshell> SigParser.parse("Take 1-2 tabs PO BID prn x 2 weeks", ProductContext.ofForm("TABLET"))
$2 ==> ParsedSig[minDose=1, maxDose=2, method=Take, route=PO, frequencyCode=BID, duration=2, durationUnit=W,
durationSpecifiedByUser=true, prn=true, suggestedQuantity=56, noQuantityReason=null, …]
jshell> SigParser.parse("Take 1 tab 9 BID x 7 days", ProductContext.ofForm("TABLET")).noQuantityReason()
$3 ==> UNREAD_TEXT
```

`SigParser.parse` is a pure function. It keeps no state, reads no file and no database, never throws for any text, and can be called from any thread.

### The product

The same words can mean different quantities for different products, so the parser is told what the card knows. `ProductContext` has these parts, all of which may be empty (or `false`):

| Part | Example | Used for |
| --- | --- | --- |
| `drugForm` | `TABLET`, `OPHTHALMIC SOLUTION` | which units and places make sense; what `OD` and `OS` mean |
| `dosage` | `500.0mg`, `250.0mg/5.0ml` | turning milligrams into tablets or millilitres |
| `unit` | `gm` | whether a gram is a gram of the drug or of the cream |
| `unitName` | `boxes` | the dispensing unit the prescriber typed; the caller then suggests nothing |
| `customNote` | `true` | a note without a drug |
| `names` | one name per line | taking the product's own name out of the directions; the strength of a drug typed in by hand |
| `requireKnownStrength` | `true` | disables the bare-numbered typed-name fallback after a product edit strips a known strength |
| `routeHint` | `OPHTHALMIC`, `OTIC`, `S01ED01` | optional catalog route or WHO ATC hint when the drug database splits dosage form and route |

### The answer

`ParsedSig` is a record. A part that the directions do not state, or that has no single value, is empty.

| Part | Meaning |
| --- | --- |
| `minDose`, `maxDose` | `ExactAmount`, in units of the product, for one place; zero when unknown or when the doses differ |
| `method`, `route` | as saved with the prescription (`Take`, `PO`) |
| `frequencyCode` | as saved (`BID`, `q8h`, `every 2 days`, `21 days of 28`); empty when there is no single schedule, for doses around one event, and when the directions name a second one, such as “increase to BID” |
| `duration`, `durationUnit` | `"7"` and `D`, `W` or `M`; `"0"` when no length is written |
| `durationSpecifiedByUser` | whether the length is written, not derived |
| `prn` | whether the drug is taken as needed |
| `suggestedQuantity` | units to dispense, rounded up; 0 when there is no quantity |
| `suggestedQuantityText` | exact decimal quantity for measured volumes (`mL`) or weights (`g`), or integer text for counted units; empty when there is no quantity |
| `quantityUnit` | `mL` or `g` for measured quantities; empty for counted units or none |
| `atMost` | whether the calculated quantity is an upper bound for an as-needed direction |
| `skippedWords` | passed-text fragments containing dosing or numeric words set aside and surfaced in the card notice |
| `noQuantityReason` | why there is none; `null` when there is one, or nothing was typed |
| `unreadText` | the words that were not understood, as typed |
| `clarifications`, `saveBlocker` | `clarifications` holds all questions for the prescriber; `saveBlocker` is the single question that stops the save (or `null`) |
| `suggestionSites` | by how many places the card multiplies when it converts between dose, length and quantity itself; 0 when it must not convert |
| `pairedPlace` | `eye`, `ear` or `nostril` when the dose goes into both of a pair |
| `calendarDependent` | whether the saved frequency code alone loses treatment days in a partial week (disables single-schedule redraw and preview) |

The saved dose, frequency and length for a few directions:

| Directions | Product | Dose | Frequency | Length | Quantity |
| --- | --- | --- | --- | --- | ---: |
| Take 1-2 tabs PO BID prn x 2 weeks | tablet | 1-2 | BID | 2W | 56 |
| Take 1/2 tab every other day x 14 days | tablet | 1/2 | every 2 days | 14D | 4 |
| Take 1 tab daily on weekdays x 4 weeks | tablet | 1 | 5 days weekly | 4W | 20 |
| Take 1 tab in the morning and 2 at bedtime x 7 days | tablet | | | 7D | 21 |
| Take 2 tabs daily x 3 days, then 1 tab daily x 4 days | tablet | 2 | OD | 7D | 10 |
| Take 500 mg BID x 7 days | tablet, 250 mg | 2 | BID | 7D | 28 |
| Take 1 tab now, then 1 tab BID x 7 days | tablet | 1 | BID | 8D | 15 |
| Take 2 tabs now, then 1 tab BID x 7 days | tablet | 2 | | 8D | 16 |
| Take 1 tab prn, max TID x 10 days | tablet | 1 | TID | 10D | 30 |
| Take 1 tab daily x 30 days, may increase to 2 tabs daily | tablet | 1 | OD | 30D | none |
| Take 1 tab daily x 30 days, may increase to 1 tab BID | tablet | 1 | | 30D | none |
| Apply BID x 2 weeks | cream | | BID | 2W | none |
| Inject 12 units SC QHS x 30 days | no product | | QHS | 30D | none |

### How the rest of CARLOS uses it

`RxUtil` is the only class that calls `SigParser`, `SigDispense`, and `DispenseCountParser`. Its methods are what the other classes use:

| Method | Used for |
| --- | --- |
| `RxUtil.instrucParser(rx)` | reads the directions of a prescription into its fields when the card changes. It suggests a quantity only if no dispensing unit is set |
| `RxUtil.readStoredDirections(rx)` | reads the directions of a saved prescription without changing it |
| `RxUtil.eyeDirectionClarification(text, rx)` | the question that stops a save, or nothing |
| `RxUtil.quantitySuggestionSites(rx)` | the multiplier for single-schedule quantity preview and inverse duration |
| `RxUtil.wholeDurationUnits(…)`, `RxUtil.findDuration(…)` | the length that follows from a typed quantity |
| `RxUtil.administrationUnit(rx)` | canonical administration unit label (`Tabs`, `Caps`, `Drops`, `mL`, `Patch`, `Puffs`, `Sprays`, `Supp`, `gm`, or empty) for fail-closed redraws |
| `RxUtil.previewDispenseAmount(…)` | exact rational dispense count for `WriteScript.jsp` legacy previews |
| `RxUtil.hasKnownProductStrength(rx)` | whether the staged product supplies a known numeric strength for conversion and `requireKnownStrength` tracking |
| `RxUtil.isStrengthUnit(…)`, `isBareQuantity(…)`, `comparableDispensingUnit(…)`, `isSameDispensingUnit(…)` | single source of truth for strength-unit and dispensing-unit compatibility |

`SigDispense` decodes standalone saved frequency codes directly via `ScheduleParser` and `ScheduleCombiner` and converts between quantity and length through `Timetable`, alongside product/dispensing-unit and legacy preview arithmetic. `DispenseCountParser` finds a count of tablets written for the pharmacy.

The full-page editor is retired. Its preview logic remains covered by compatibility tests. Prescribers use the prescription card. Tabbing past a renewal’s unchanged quantity leaves its status intact. Changing the product requires checking the directions again.

### From text to answer

Each stage works on the result of the one before. No stage goes back to the text, and there is no regular expression in the package.

| Stage | Class | Result |
| --- | --- | --- |
| 1. Text | `SigText` | one kind of white space; over 8,000 characters the directions are not read |
| 2. Tokens | `SigLexer`, `WrittenNumbers`, `FrenchWords`, `ProductNames`, `CombinedStrengths`, `WrittenStrengths`, `MisspeltWords` | words and numbers in one spelling, without the product's own name |
| 3. Phrases | `SigPhraseParser`, `PassedText`, and the `*Rules` and `*Parser` classes | doses, schedules, places, lengths, limits, doubts, and skipped-text notices |
| 4. Steps | `SigStepComposer`, `ImpliedPartResolver`, `RepeatedDoseResolver` | a `SigReading`: which dose goes with which schedule and length |
| 5. Answer | `SigAnswerComposer`, `ProductDoseResolver`, `CombinationDoseResolver`, `CourseCalculator`, `MaximumDoseValidator`, `QuestionResolver`, `RouteResolver` | the `ParsedSig` |

One direction on its way through the stages:

| Directions | Product | Dose | Frequency | Length | Quantity |
| --- | --- | --- | --- | --- | ---: |
| Take 2 (two) tabs p.o. daily x 3/7, then 1 daily x 4 days for asthma | tablet | 2 | OD | 7D | 10 |

1. **Tokens.** `2 (two)` becomes one number, `p.o.` the word `po`, and `3/7` a ratio.
2. **Phrases.** From left to right: method *take*, dose *2 tablets*, route *PO*, schedule *once a day*, course *3 days*, joint *then*, dose *1*, schedule *once a day*, course *4 days*. “For asthma” is a reason and leaves no phrase.
3. **Steps.** The joint *then* starts a second step. Its dose has no unit, so it takes over *tablet* from the first step.
4. **Answer.** 2 × 3 + 1 × 4 = 10. The card saves the dose and the schedule of the first step and the length of the whole course.

### Tokens

A `SigToken` has a kind, the word in its agreed spelling, the text as typed, and a value if it is a number.

- **Every way of writing a number gives one token:** `1,000`, `0.5`, `½`, `1 1/2`, `one and a half`, `2 (two)`, `2 fois`. A number with digits that make no sense (`1 3/0`) becomes an `UNREADABLE_NUMBER`, and the direction has no quantity.
- **Abbreviations get one spelling:** `b.i.d.`, `B I D` and `bid` are the same word, and so are `÷` and `divided`. What a word means is decided once, here, and not again in later stages.
- **French words become the English words** that the grammar knows, if the directions as a whole are French. `SigTokens.isFrench` keeps this in mind for the later stages.
- **Misspelt dosing words** are mended if exactly one dosing word is a single slip away. Units and periods are mended only behind a number.
- **The product's own name is taken out**, with its strength, so that “Metformin 500 mg: take 1 tab BID” has one dose.
- The text as typed is kept, because the message on the card quotes it.

### Phrases

`SigPhrase` is a sealed type, so the compiler makes sure that every kind is handled where the steps are put together. The most important kinds:

| Phrase | Written as |
| --- | --- |
| `Dose` | 1 tab, 1-2 tabs, 500 mg |
| `Schedule` | BID, every 2 days, on Mon and Wed, at bedtime |
| `ExcludedFrequency` | NOT DAILY, do not take twice daily, not at bedtime |
| `StartDay` | starting Monday |
| `Course` | for 7 days, x 2/52, for 6 doses |
| `Site` | in both eyes, in each nostril |
| `Method`, `Route` | take, PO |
| `AsNeeded`, `OnOccasion`, `OnCondition` | prn; after each loose stool; if in pain |
| `Maximum` | max 8 per day |
| `Dispensed` | Mitte 30 |
| `Joint` | comma, and, or, full stop, then |
| `Cycles`, `RepeatedCourse`, `DaysOff` | x 6 cycles, every 21 days, 7 days off |
| `Doubtful` | anything that was seen and cannot be counted, with its `SigDoubt` |

`SigPhraseParser` goes through the tokens once. At each position it asks its rules in order, and the first rule that knows the text reads a phrase and says where to go on. The order is part of the grammar and stands in two lists, one for text that is a direction and one for text that is a note. `SigPhraseScan` holds the state of the reader: the phrases so far, and whether the text at hand gives a dose, follows a complete dose, or is a remark.

The work is split by subject. A `*Parser` reads one kind of thing at a position (`ScheduleParser` reads schedules) and knows nothing of the rules. A `*Rules` class decides whether the thing is wanted there.

**The last rules are the safety net.** A word that no rule used is a remark only if the direction before it is complete, if it follows “for”, or if it is one of the known words of remarks and complaints. Any other word leaves a doubt, and a doubt means no quantity. In French directions nothing is taken for a remark because the direction is complete: from the first dose on, every word has to be known. The list of French words is short, and a word such as “augmenter” would be missed.

### Doubts, reasons and questions

A `SigDoubt` is one exact way in which a quantity could be wrong. The prescriber sees the shorter `NoQuantityReason` it belongs to. If the direction is for the eyes, some doubts also ask a `SigClarification`.

| Reason on the card | Doubts | Directions | Product | Quantity |
| --- | --- | --- | --- | --- |
| `UNREAD_TEXT` | `UNKNOWN_WORD`, `UNREAD_NUMBER`, `NOT_A_NUMBER`, `UNREAD_AMOUNT`, `UNCONFIRMED_AMOUNT`, `UNREAD_SCHEDULING_WORD`, `UNREAD_STEP`, `UNFINISHED`, `UNRESOLVED_OMISSION`, `RELATIVE_STOP`, `BOUNDARY_WORDS`, `CONDITION_SCOPE` | Take 1 tab BID xyzzy x 7 days | tablet | none |
| `TWO_READINGS` | `BOUNDARY_UNKNOWN`, `REVERSED_RANGE`, `ALTERNATIVE_DOSE`, `ALTERNATIVE_SCHEDULE`, `TWO_DOSES`, `TWO_AMOUNTS`, `PACKAGE_SIZE`, `TWO_SCHEDULES`, `CONFLICTING_FREQUENCIES`, `SCHEDULES_DIFFER`, `TIMES_DIFFER`, `TIMES_UNCLEAR`, `COUNT_OPEN`, `NUMBER_UNCLEAR`, `SAME_TIME_TWICE`, `SAME_DAY_TWICE`, `BIWEEKLY`, `SCHEDULE_WITHOUT_DOSE`, `OTHER_DAYS`, `RIGHT_EYE_OR_DAILY`, `UNIT_MISSING` | Take 1 tab or 5 mL BID x 7 days | tablet | none |
| `MAY_CHANGE` | `CONDITIONAL_DOSE`, `DOSE_CHANGE`, `FREQUENCY_CHANGE`, `DOSE_LEFT_OUT`, `EXTRA_DOSE`, `EXTRA_DOSE_AT_A_TIME`, `MAY_REPEAT`, `LIMITED_USE`, `HOURLY_WHILE_AWAKE` | Take 1 tab BID x 7 days. May take an extra tablet if needed | tablet | none |
| `LENGTH_UNCLEAR` | `LENGTHS_DIFFER`, `LENGTH_OPEN` | Take 1 tab daily x 7 days for 2 weeks | tablet | none |
| `TOO_SHORT` | `COURSE_TOO_SHORT` | Take 1 tab every 2 weeks x 7 days | tablet | none |
| `DAYS_OFF` | `DAYS_OFF`, `DAYS_OF_A_PERIOD`, `CALENDAR_UNRESOLVED` | Take 1 tab daily on dialysis days x 4 weeks | tablet | none |
| `OVER_MAXIMUM` | `OVER_MAXIMUM`, `DOSE_OVER_MAXIMUM` | Take 2 tabs QID x 7 days, max 6 tabs daily | tablet | none |
| `MAXIMUM_UNCLEAR` | `MAXIMUM_NOT_COMPARABLE` | Take 1 tab BID x 7 days, max 10 mL daily | tablet | none |
| `SITES_UNCLEAR` | `SITES_DIFFER`, `SITES_UNKNOWN`, `SITE_OF_AN_ORAL_PRODUCT`, `TOTAL_DIFFERS` | Take 1 tab in the left eye BID x 7 days | tablet | none |
| `STRENGTH` | `STRENGTH_NOT_CONVERTIBLE`, `STRENGTH_CONTRADICTS_COUNT`, `ACTIVITY_MASS_MISMATCH` | Take 2 x 500 mg BID x 7 days | tablet, 250 mg | none |
| `STRENGTH_UNKNOWN` | `STRENGTH_UNKNOWN` | Take 2 g BID x 7 days | tablet | none |
| `DOSE_FORM` | `UNIT_OF_ANOTHER_FORM` | Take 1 puff BID x 7 days | tablet | none |
| `UNITS_DIFFER` | `UNITS_DIFFER` | 1 tab BID x 7 days then 1 puff BID x 7 days | no product | none |
| `DOSE_IN_UNITS` | `DOSE_IN_UNITS` | Take 12 units TID x 7 days | no product | none |
| `IMPLAUSIBLE` | `IMPLAUSIBLE_RATE`, `IMPLAUSIBLE_COUNT`, `COURSE_TOO_LONG` | Take 1 tab 100 times daily x 7 days | tablet | none |
| `STEP_INCOMPLETE` | `STEP_INCOMPLETE`, `LAST_STEP_OPEN` | Take 1 tab daily x 7 days then 1 tab BID | tablet | none |
| `DISPENSED_DIFFERS` | `DISPENSED_DIFFERS` | Take 1 tab daily x 7 days. Dispense 15 tablets | tablet | none |
| `NO_FREQUENCY` | `TOTAL_WITHOUT_SCHEDULE`, or no schedule at all | Take 1 tablet for 7 days | tablet | none |
| `NO_DOSE` | no dose at all | Use as discussed x 7 days | tablet | none |
| `NO_LENGTH` | no length at all | Take 1 tablet BID | tablet | none |
| `UNCLEAR` | none; for a doubt that has no reason of its own | | | |
| `TOO_LONG` | none; the text is not read | | | |

If a direction leaves several doubts, `SigAnswerComposer` shows the highest-severity one (unread text before a contradiction, a contradiction before an ambiguity, and an ambiguity before an open course; first seen within the same tier). If only the use is open (`MAY_REPEAT`, `LIMITED_USE` and the like) and a count for the pharmacy is written, the count is the quantity.

A question (`saveBlocker`) stops the save for unclear eye directions, conflicting frequencies for a single dose (`FREQUENCY`), a reversed dose range (`REVERSED_BOUNDS`) or a written dispensing count that differs from the course (`DISPENSING`). `SiteParser` checks whether the product and the wording allow an eye dose before treating `OD` as ambiguous. A generic drop with no other site can be an eye drop. An oral, nasal or ear drop uses `OD` for once daily. Once the site and frequency are clear, any further conflicting rate is a frequency question. `QuestionResolver` selects the question to show.

### Rules that decide an answer

**Numbers.** `ExactAmount` is a fraction. Doses, rates and days are added and multiplied as fractions. For counted dosage forms (tablets, capsules, drops, puffs, patches, suppositories), the quantity rounds up once at the very end; for measured volumes (`mL`) and weights (`g`), `suggestedQuantityText` preserves the exact terminating decimal (Decision 7, such as `37.5` or `3.5`) while `suggestedQuantity` holds the rounded-up integer count. Schedules in hours, days, weeks and months count whole administrations. Other schedules stay exact.

**Lengths.** A month is 30 days. For named weekdays the written start is day one. Count full weeks first, then the scheduled days in the remainder. If the number of treatment days depends on information the directions omit, withhold the quantity. An unresolved eye schedule also requires clarification before saving.

| Directions | Quantity | Working |
| --- | ---: | --- |
| Take 1/3 tab TID x 7 days | 7 | exactly one tablet a day |
| Take 2 tabs q8h x 1.5 days | 10 | five whole administrations |
| Take 1 tab TID x 1.5 days | 5 | 4.5, rounded up |
| Take 1 tab every 3 days x 7 days | 3 | days 1, 4 and 7 |
| Take 1 tab daily, 5 days per week, for 10 days | none | the treatment days in the last three days are unknown |
| Take 1 tab on Mondays and Tuesdays for 10 days starting Monday | 4 | days 1, 2, 8 and 9 |
| Take 1 tab on Mondays and Fridays for 11 days starting Monday | 3 | days 1, 5 and 8 |
| Take 1 tab on Mondays and Tuesdays for 10 days | none | the starting weekday matters |
| Take 1 tab on Mondays and Tuesdays for 14 days | 4 | two complete weeks |
| t/th take 3 tablets each morning for 21 days | 18 | Tuesday and Thursday for three weeks |
| m/w/f take 1 tablet twice a day for 14 days | 12 | two doses on each of six days |
| Take 1 tab weekly x 3 months | 13 | 90 days hold 13 weekly doses |

**A schedule written twice is checked, never added.** Only “and” with a time of day adds a dose, and only if the schedule before it does not say the whole day.

| Directions | Quantity | Working |
| --- | ---: | --- |
| Take 1 tab twice daily (BID) x 7 days | 14 | the same twice |
| Take 1 tab daily in the morning x 7 days | 7 | the time of the daily dose |
| Take 1 tab BID and at bedtime x 7 days | 21 | one more dose |
| Take 1 tab daily and at bedtime x 7 days | none | one dose or two |
| Take 1 tab BID and as needed x 7 days | none | extra doses, nobody knows how many |

**`OU`, `OS` and `OD`** are eyes on an eye product and with eye wording, and `OU` and `OS` also without a dose form. On a tablet `OS` is by mouth. Between two amounts, `ou` is the French “or”.

| Directions | Product | Quantity | Working |
| --- | --- | ---: | --- |
| 1 OU BID x 7 days | no product | 28 | both eyes |
| Take 1 tab OS BID x 7 days | tablet | 14 | by mouth |
| Take 1 tab OU BID x 7 days | tablet | none | a tablet for the eyes |
| Prendre 1 ou 2 comprimés BID x 7 jours | tablet | 28 | 1 or 2 |
| 1 drop OS OD x 7 days | eye drops | 7 | left eye, once daily |
| 1 drop OD BID x 7 days | eye drops | 14 | right eye, as `BID` says how often |
| 1 drop OD x 7 days | oral drops | 7 | once daily |
| 1 drop OD x 7 days | ear drops | 7 | once daily |

**Places.** “In the eyes”, “in both eyes”, “in each eye” and “to the affected eyes” are two, “in the affected eye” is one, and “eye(s)” is open. Without a place, one is counted. Ears and nostrils work the same way. The stored dose is the amount for one place; if an amount is shared between the eyes, it is the whole amount and the multiplier is 1.

| Directions | Product | Dose | Quantity |
| --- | --- | --- | ---: |
| 1 drop in each eye twice weekly x 4 weeks | eye drops | 1 | 16 |
| 2 drops total (1 in each eye) twice weekly x 4 weeks | eye drops | 1 | 16 |
| 2 drops (split between both eyes) twice weekly x 4 weeks | eye drops | 2 | 16 |

**Numbers without a unit.** `Take 2 daily` is two tablets. A number that is not whole may be an amount of the drug. It has no quantity if it is no usual part of a tablet (`0.125`, `1/5`, `12.5`), or if it is a decimal that comes to a usual number of tablets by the strength (`2.5` of a 5 mg tablet). A written fraction (`1/2`, `1 1/2`) and “half” are always parts of a tablet. Whole numbers up to 4 count tablets. From 5 to 20 there is no quantity if the number is a multiple of 5, or if the strength turns it into another usual number of tablets. Above 20 the number is an amount of the drug, and the strength says how many tablets hold it. A bracket that agrees settles the matter.

| Directions | Product | Quantity | Working |
| --- | --- | ---: | --- |
| Take 6 daily x 7 days | tablet, 500 mg | 42 | only tablets can be meant |
| Take 12 daily x 30 days | tablet, 3 mg | none | 12 mg are four tablets |
| Take 500 BID x 7 days | tablet, 500 mg | 14 | 500 mg |
| Take 5 (50 mg) daily x 30 days | tablet, 10 mg | 150 | five tablets hold 50 mg |

**The unit of the step before.** In a later step, or after “now”, a number without a unit takes the unit of the dose before it, if it is about as large (at most four times larger or smaller). This holds for millilitres, for amounts of drug above 4, and for counted units other than tablets and capsules. After tablets, 5 or 10 may be the strength. A small number after an amount of drug has a quantity only if both readings agree.

| Directions | Product | Quantity | Working |
| --- | --- | ---: | --- |
| Take 40 mg daily x 5 days then 20 daily x 5 days | tablet, 10 mg | 30 | 4 and 2 tablets a day |
| Take 1 sachet BID x 3 days then 1 daily x 7 days | powder | 13 | sachets |
| Take 2 tabs daily x 7 days then 5 daily x 7 days | tablet, 5 mg | none | five tablets, or 5 mg? |

**Even reductions.** “Decrease by 5 mg every 5 days until finished” is written out step by step in `ImpliedPartResolver`, if the dose is taken once a day and the steps come out at nothing. With several doses a day it is open which of them goes down, and there is no quantity.

**Doses around one event.** `EventDoseParser` reads the moments before and after an operation, a scan, a flight and so on, and `EventRules` counts each of them once. “Each flight”, and events that usually come back (chemotherapy, treatment, injection, travel), leave the total open. After a regular course such a dose is added only if “and”, “plus” or “then” joins it. A list of ascending times that ends in months, weeks, days or hours (`at 0, 2 and 6 months`) is a dose series, not a list of clock times.

**One more dose.** “Another”, “one more”, “an extra” and “a second dose” are read in `RepeatRules`. With a time of its own the dose is counted. If the schedule already has a second dose, the words are about that one. In all other cases, and always after “if” or “prn”, there is no quantity.

**Sums and totals.** `DoseSumParser` reads what is written beside a dose to show how it is made up, and every part has to agree with the others and with the strength. A *total* may be larger than the tablets hold, because the patient may take another strength as well. It may not be smaller. A total for the day that also gives the only schedule has to be exact. An amount taken *with* the dose is another product. If a total is written, what the other product leaves of it has to be what this one holds.

| Directions | Product | Quantity | Working |
| --- | --- | ---: | --- |
| Take 2 tabs (250 mg x 2 = 750 mg) BID x 7 days | tablet, 250 mg | none | a wrong sum |
| Take 1 tab (total dose 25 mg) daily x 30 days | tablet, 50 mg | none | one tablet holds more |
| Take 1 tab for a total of 75 mg daily x 30 days | tablet, 50 mg | none | one tablet a day, or one and a half? |
| Take 2 tabs with 25 mg tab daily x 30 days | tablet, 25 mg | none | two tablets a day, or three? |
| Take 1 tab + 25 mg daily x 30 days | tablet, 50 mg | none | which 25 mg? |

**Combination products.** The order of the amounts does not matter. A direction that names two amounts has to name both strengths of the product, also beside a count. One amount is enough if it can be only one of the ingredients. If it is the strength of one ingredient and a usual part of the other, there is no quantity.

On a product label, `5/10 mg` names two ingredient strengths. Common fractions such as `1/2 mg` on a label are ambiguous, so CARLOS withholds conversion. The same rule applies to a pasted fraction slash (`1⁄2 mg`). Write `0.5 mg` for an unambiguous half-milligram strength. In the directions, `1/2 mg` still means half a milligram. For patches, an explicit release rate must match the time period on the label.

| Directions | Product | Quantity | Working |
| --- | --- | ---: | --- |
| Take 125/875 mg BID x 7 days | tablet, 875 mg/125 mg | 14 | the tablet's two amounts |
| Take 875 mg BID x 7 days | tablet, 875 mg/125 mg | 14 | only one ingredient can be meant |
| Take 25 mg daily x 30 days | tablet, 50 mg/25 mg | none | one tablet by one ingredient, half a tablet by the other |
| 2 puffs (125/25) BID x 30 days | inhaler, 250 mcg/25 mcg | none | another strength |

**Amounts of drug.** The strength comes from the product's record, or from the name of a drug that was typed in by hand. Without a strength, a bare strength dose is withheld (`STRENGTH_UNKNOWN`) rather than guessed as one unit; only an explicit unit count (`2 x 500 mg`, `500 mg (1 tablet)`) or a matching numbered drug name (`Lipitor 20` with `20 mg`) is counted. An amount in brackets that is repeated in tablets is one dose; an amount before a bracket that holds the dose is the size of the package. An amount of the element (“150 mg elemental iron”) is not converted, because the strength on file may be that of the salt.

| Directions | Product | Quantity | Working |
| --- | --- | ---: | --- |
| Take 1500 mg daily x 7 days | tablet | none | no strength on file |
| Take 1600 mg daily x 7 days | tablet | none | no strength on file |
| Take 1000 IU daily x 30 days | tablet, 25 mcg | none | converting activity to mass requires verified ingredient information |
| Take 1000 IU (2 tabs) daily x 7 days | tablet, 0.025 mg | none | a written count cannot resolve the incompatible measures |
| Take 1000 IU daily x 30 days | tablet, 1000 IU | 30 | one tablet per dose |
| Take 50 units (0.5 mL) SC QHS x 10 days | no product | 5 | 0.5 mL × 10 |
| Take 500 mg (1 tablet BID) x 7 days | tablet | 14 | the tablets are the dose |
| Apply 30 g (1 pump BID) x 7 days | gel | none | 30 g is the size of the tube |

**Containers.** If the strength has a volume (`300 mg/5 mL`), it is what one vial, ampoule, syringe or pen holds, and an amount written beside the containers has to agree with it. A strength per 1 mL, or without a volume, says nothing about the container, so the count is used as it is.

**Divided doses.** The reading keeps the daily total and the stated portion count and frequency. Supply calculations still use the conversion and divisibility checks. The card uses the administration fields on `ParsedSig` when saving. For `300 mg/day divided BID` it keeps BID and leaves the individual dose unset. For `300 mg/day in 2 divided doses` it also leaves the frequency code unset. The full directions travel with the prescription and are available to the CDS writer.

**Routes.** The saved route is a written code. If there are several, it is the first of `PO`, `SL`, `IM`, `SC`, `PATCH`, `TOP.`, `INH`, `SUPP`, then the eye, and not the first written.

**Saved frequencies.** A typed abbreviation keeps its letters (`bid`, `q6h`). A schedule without a common abbreviation gets a readable code of its own, which `SigDispense` decodes directly through `ScheduleParser` and `ScheduleCombiner` and converts through `Timetable`.

| Directions | Frequency | Quantity |
| --- | --- | ---: |
| Take 1 tab twice daily every other day x 14 days | BID every 2 days | 14 |
| Take 1 tab on weekdays x 4 weeks | 5 days weekly | 20 |
| Take 1 tab twice a day on Mondays and Thursdays for 4 weeks | BID 2 days weekly | 16 |
| Take 1 tab daily, 21 days on, 7 days off x 12 weeks | 21 days of 28 | 63 |
| Take 1 tab BID every other week x 4 weeks | BID alternate weeks | 28 |
| Take 1 tab 2 or 3 times a day x 7 days | TID | 21 |
| Take 1 tab BID/TID x 7 days | BID-TID | 21 |
| Take 1 tab the night before surgery | | 1 |

**Notes.** Other people's schedules are not the patient's: “Check blood pressure twice weekly”, “Discard bottle 28 days after opening” and “Follow up in 2 weeks” supply neither a frequency nor a length. A hold or a smaller dose on a condition (“Hold if HR < 60”, “may decrease to 1 tab”) leaves the course as written. A planned reduction (“reduce when better”) and a possible increase leave it open. The dose up to then is still saved, and so is the frequency, unless the change names another one (“increase to BID”) or a dose depends on a condition (“2 tabs if BP is high”).

Compare warnings against the completed schedule. “Daily on Mondays” describes a weekly dose. “NOT DAILY” conflicts with a daily dose, including twice a day, but agrees with that Monday schedule. The check applies to the entire direction, so spell out the scope of a warning in a multi-step course. An unconditional stop that disagrees with the stated duration leaves the duration and quantity blank. A conditional stop leaves the planned course intact.

When a four-week course includes “omit every second dose” or “hold the first week”, the card quotes the unresolved words and leaves the quantity and frequency blank. It keeps the written four weeks. For “discontinue today” or “stop tomorrow”, it keeps the frequency and leaves the duration and quantity blank. Neither notice by itself prevents saving. The existing checks on an explicit dispensing count still apply, even when that count matches the original course and the prescriber enters a different quantity.

### Teaching it a new wording

1. **Write down the answer first.** Add the directions to a file in `src/test/resources/prescript/sig/answer-key`, with the arithmetic that leads to the quantity. If the answer is open to discussion, it is `none`.
2. **Look at what the parser sees.** Call `SigParser.parse` in `jshell`. `unreadText` names the word that stopped it. `SigReadingText` and `SigPhraseText`, two helpers of the tests, write out the steps and phrases of a direction.
3. **Put the wording where it belongs.**
   - Another spelling of a known word: the reader that owns the word, or the word lists of `SigVocabulary` and `FrenchWords`.
   - A word that never changes a dose, such as a complaint: `ComplaintWords`, or a group of `SigVocabulary` for remarks.
   - A new way to write a number: `WrittenNumbers`.
   - A new way to say how much, how often, where or how long: `DoseParser`, `ScheduleParser`, `DayTimeParser`, `SiteParser`, `CourseParser`, `CycleParser` or `EventDoseParser`.
   - A phrase that is read correctly but in the wrong place: the rule in the `*Rules` classes, or its position in the lists of `SigPhraseParser`.
   - Phrases that are right and add up wrongly: `SigStepComposer` and its helpers.
4. **Think of the neighbours.** Most mistakes come from a new rule that also reads something else. Add key rows for wordings that must not change: the same words with `daily` behind them, after `then`, in brackets, in a note.
5. **Run the tests**, then look at what moved in the recorded answers (below). An answer that moved without being meant to is a mistake.
6. **If the answer now differs from release 2026.08**, name the rule in `decisions.tsv` that explains it in the key row and refresh `docs/rx/sig-parser-behaviour-changes.md`.

Never add a rule that turns a doubtful direction into a number because the number is usually right. If two prescribers could disagree about it, it stays blank.

### Tests

```sh
# everything about directions (all prescript.sig tests plus card/util integration)
mvn test -Dtest='*ParserUnitTest,Sig*UnitTest,ExactAmountUnitTest,MisspeltWordsUnitTest,ProductUnitTest,RouteResolverUnitTest,ScheduleUnitTest,SpellingUnitTest,RxUtil*UnitTest,StagedSig*UnitTest'
# after a change that is meant to change answers: rewrite the recorded answers, then read the diff
mvn test -Dtest='SigRecordedAnswersUnitTest' -Dcarlos.sig.record=true
git diff src/test/resources/prescript/sig
```

| Test | What it holds |
| --- | --- |
| `SigAnswerKeyUnitTest` | the full answer key, quantity withholding for incomplete published directions and source links for filtered FDA examples |
| `SigGateDirectionsUnitTest` | regression gate sets (`gate-directions.tsv`); fails on any wrong quantity |
| `SigRecordedAnswersUnitTest` | what the parser makes of published directions. Nobody reviewed these; they show what a change does |
| `SigGeneratedDirectionsUnitTest` | directions built from parts with a known total, in many spellings and orders |
| `SigRobustnessUnitTest` | random and very long texts: no exception, and time in proportion to the length |
| `SigArchitectureUnitTest` | the layers, the public classes, no regular expression, only the JDK |
| `SigParserGuideUnitTest` | the examples, messages and class names on this page |
| `SigLexerUnitTest`, `SigPhraseParserUnitTest`, `SigStepComposerUnitTest`, `SigParserUnitTest`, … | one stage or class at a time |
| `AlternatingDoseParserUnitTest`, `DoseSumParserUnitTest`, `EventDoseParserUnitTest`, `ExactAmountUnitTest`, `MisspeltWordsUnitTest`, `NumberedWeekParserUnitTest`, `ProductUnitTest`, `RouteResolverUnitTest`, `ScheduleUnitTest`, `SpellingUnitTest` | dedicated unit suites for individual values, products, schedules, and phrase parsers |
| `RxUtil*UnitTest`, `StagedSig*UnitTest` | current card and legacy preview behavior |

### Published directions

See [language coverage and design priorities](rx/sig-language-coverage.md) for examples of rare wording, sampling limits and proposed tests.

Directions that other people have published are the outside check of the parser: their wording is not ours.

| Source | Licence | Full answer key | Withholding only | Recorded outputs |
| --- | --- | ---: | ---: | ---: |
| NHS Digital, *Dose Syntax Implementation for FHIR* | OGL v3.0 | 12 | | |
| HL7 FHIR R4 and R5, example resources | CC0 1.0 | 26 | | |
| Selby, R package *doseminer* | MIT | 25 | | |
| Karystianis et al. 2016 | CC BY 4.0 | 25 | 39 | |
| McTaggart et al. 2018 | CC BY 4.0 | 4 | 9 | |
| PxCorpus, Kocabiyikoglu et al. 2022 (French) | CC BY 4.0 | 233 | | 1,727 |
| U.S. Food and Drug Administration, adverse event files | public domain, CC0 1.0 | 39 | 16 | 27,978 |

The columns overlap. The FDA cases are selected from the recorded texts. The two UK studies share one direction,
counted once here. Withholding checks require an empty quantity and a reason. They leave the other fields unscored.

The [`README.md`](../src/test/resources/prescript/sig/README.md) of the test folder gives the authors, the links and what was changed, and `REUSE.toml` beside it records copyright and licence of every file. After a change, count these sets apart from our own directions. A change that improves our own rows and makes these worse fits only the rows it was written for.

### The classes

A class uses the classes of its own layer and of the layers above it in this table. `SigArchitectureUnitTest` holds this and fails on a cycle.

| Layer | Classes |
| --- | --- |
| Values | `ExactAmount`, `Spelling`, `SigToken`, `SigTokens`, `DoseUnit`, `DayMoment`, `Timetable`, `Course`, `Site`, `Dose`, `ScheduleCodes`, `Schedule`, `ScheduleCombiner`, `SigPhrase`, `PhraseMatch`, `SigDoubt`, `SigClarification`, `NoQuantityReason`, `ParsedSig`, `SigText`, `ProductContext` |
| Words | `SigVocabulary`, `ComplaintWords`, `FrenchWords`, `WrittenNumbers`, `SigLexer`, `MisspeltWords` |
| Product | `UnitCount`, `ProductForm`, `ProductStrength`, `ProductCatalogue`, `ProductNames`, `CombinedStrengths`, `WrittenStrengths` |
| Readers | `AmountParser`, `DoseParser`, `DoseSumParser`, `DayTimeParser`, `CourseParser`, `EventLengthParser`, `EventDoseParser`, `CycleParser`, `ScheduleParser`, `SiteParser`, `SupplyParser`, `HoldClauseDetector`, `ConditionParser`, `AsideAmountParser`, `NoteTimingParser`, `NoteParser`, `NumberedWeekParser`, `AlternatingDoseParser` |
| Rules | `SigReaders`, `PhraseBuffer`, `ScanState`, `SigPhraseScan`, `SeparatorRules`, `PharmacyRules`, `RemarkRules`, `DoseRules`, `ScheduleRules`, `CourseRules`, `PlaceRules`, `EventRules`, `RepeatRules`, `ChangeRules`, `OccasionRules`, `NoteRules`, `BesideDoseRules`, `MixtureRules`, `LeftoverRules`, `PassedText`, `PhraseBorders`, `PhraseRuleTable`, `SigPhraseParser` |
| Reading | `SigReading`, `StepDraft`, `ImpliedPartResolver`, `RepeatedDoseResolver`, `ComposerCursor`, `ComposerState`, `DoseMerger`, `ScheduleMerger`, `CourseStepFinalizer`, `SigStepComposer` |
| Answer | `CombinationDoseResolver`, `ProductDoseResolver`, `MaximumDoseValidator`, `CourseCalculator`, `QuestionResolver`, `RouteResolver`, `SigAnswerComposer`, `DispenseCountParser`, `SigDispense`, `SigParser` |

### Speed

A direction of ordinary length takes a fraction of a millisecond. The time grows in proportion to the length, whatever the text holds, and `SigRobustnessUnitTest` keeps it so. Directions of more than 8,000 characters are saved as written and not read.

### Looking into a wrong answer

1. Get the exact directions and the product's form, strength, name and unit. The same words on another product can have another answer. Use made-up directions in tests and reports, never a patient's.
2. Run them through `SigParser.parse` with that product.
3. A wrong number is urgent. Find the stage that went wrong: the phrases (was a word taken for something it is not?), the steps (does the dose belong to that schedule?) or the conversion (is the strength read correctly?).
4. A missing number is not an error in itself. Read the reason first. If the directions have one clear meaning, teach the wording as described above.
5. If the parser's answer is right and the card shows something else, look at `StagedSigCalculator` and at the browser code described in [Prescription quantity calculation](rx/prescribing-quantity-calculation.md).

### Known limits

- A product name alone cannot establish a conversion between IU and mass. For insulin and other injections, specify the dispensing quantity separately (issue #7335). Under Decision 5 (also labelled `D5` in code comments, alongside Decision 3 for PRN up-to-maximum counts and Decision 7 for exact fractional `mL`/`g` totals in [`rx/sig-parser-behaviour-changes.md`](rx/sig-parser-behaviour-changes.md)), a strength-written dose with no known product strength is withheld (`STRENGTH_UNKNOWN`); only a bare-numbered typed name matching the dose (`Lipitor 20` with `20 mg`) counts as one unit, and a product edit that removes a known strength disables that fallback as well.
- Doses by body weight, dates, tube feeding and pump rates are not calculated.
- Only English and French are read.
- The quantity counts units, not packages.
- The parser checks what the directions say, not whether they are a good idea. Interaction, allergy and dose checks are elsewhere in CARLOS.
