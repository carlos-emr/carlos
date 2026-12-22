<!-- Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-3.0-or-later -->
# Prescription quantity calculation

This guide covers the prescription card and full-page editor in CARLOS 2026.08. It is for developers and testers working on directions, quantity suggestions and save validation. The [prescriber's guide](prescribing-quantities.md) describes the controls and example orders.

## From a card edit to a staged prescription

1. [prescribe.jsp](../../src/main/webapp/WEB-INF/jsp/rx/prescribe.jsp) calls `parseIntr` when the instructions change and `updateQty` when the quantity field loses focus. [SearchDrug3.jsp](../../src/main/webapp/WEB-INF/jsp/rx/SearchDrug3.jsp) sends the corresponding `parseInstructions` or `updateQty` request.
2. [RxWriteScript2Action.updateDrug](../../src/main/java/io/github/carlos_emr/carlos/prescript/pageUtil/RxWriteScript2Action.java) checks the patient, card revision and calculation sequence. It calculates on a copy before applying the result to the staged prescription. The browser guards against replacing newer typing with an older response.
3. [RxUtil.instrucParser](../../src/main/java/io/github/carlos_emr/carlos/prescript/util/RxUtil.java) reads the instructions into the dose bounds, method, route, frequency, duration and as-needed flag. The original directions remain available for review.

What the card then does with its quantity depends on the directions and on who chose the number it shows, never on the order of the edits. `Prescription.isQuantitySuggested()` records who chose it. CARLOS chose a calculated count and the prescriber's default quantity. A number that was typed, or carried from a favourite or an earlier prescription, is the prescriber's. [RxCardQuantityResolver](../../src/main/java/io/github/carlos_emr/carlos/prescript/pageUtil/RxCardQuantityResolver.java) applies the rules.

| Result of reading the instructions | Number CARLOS chose | Number the prescriber chose |
| --- | --- | --- |
| A quantity can be calculated | Replaced by the calculated quantity | Replaced by the calculated quantity |
| Only the length of treatment is missing | The default quantity comes back, with the notice “Default quantity: no length of treatment.” The field is blank if there is no default | Stays, without a notice |
| Anything else is missing or unclear | The field is emptied, with a notice such as “Quantity not calculated: no clear dose.” | Stays, with the notice “Check the quantity, not calculated: …” |
| Eye or OD instructions need clarification | As above, and the question must be answered before the prescription is saved | As above, and the question must be answered before the prescription is saved |

A notice never blocks saving. A blank quantity is stored as no quantity and the prescription is printed without a “Qty:” line. The reason is a [NoQuantityReason](../../src/main/java/io/github/carlos_emr/carlos/prescript/sig/NoQuantityReason.java), and its wording is in the language files under `WriteScript.noQuantity.*` and `WriteScript.quantityNotice.*`. A custom note, blank instructions and a quantity with a dispensing unit such as `1 bottle` get no notice, and such a quantity is never changed.

The response gives the page four values. `calQuantity` is the number to show; `"0"` means that the page keeps the number it has. `clearCalculatedQuantity` is true when the field must be emptied, and `calQuantity` is then `""`. `quantityNotice` is the text for the status line. The request's `quantityTyped` tells the server that the number in the field was typed, even if it equals the default or its own request is still on the way. See also [dispensing units and staged edits](release-2026.08-recovery.md).

## How the directions are read

`RxUtil` hands the directions and the product's form, strength and units to the SIG parser in [`prescript.sig`](../../src/main/java/io/github/carlos_emr/carlos/prescript/sig/package-info.java), whose package documentation describes each stage and the rules the tests hold it to. Four rules decide answers a tester can see:

- **Length bound.** Whitespace runs and line ends are collapsed first, so pasted text with long blank runs reads like the tidy text. Directions still longer than 8,000 characters after that are saved as written: nothing in them is parsed, no quantity is suggested and the save is not blocked.
- **Bare `OU` and `OS`.** On an eye product, or when the directions have eye wording (“eye”, “drops”, “gtts”, “instill”), `ou`, `os`, `o.u.` and `o.s.` are eye sites in any spelling. Otherwise, on a blank drug form, a dotted or capitalised spelling (`o.u.`, `Ou`, `OU`) is read as an eye site and saved as the route; only a capital one makes the direction an eye direction that counts both eyes: “1 OU BID x 7 days” counts both eyes, “1 o.u. BID x 7 days” and “1 Ou BID x 7 days” save the route but count one site, and “1 ou BID x 7 days”, or “1 OU BID x 7 days” on a tablet, is an ordinary direction with no eye site and no route. Between two amounts (“1 ou 2 comprimes”) a lower-case `ou` is the French “or”.
- **Two routes written.** When a step writes two route codes, the route saved is the first in the order the 2026.08 parser tried them (`PO`, `SL`, `IM`, `SC`, `PATCH`, `TOP.`, `INH`, `SUPP`, then the eye sites), not the first written: “Inject 1 mL SC or IM daily” saves `IM`.
- **Notes in a later sentence.** A later sentence counts as a second dose only when it is a dose or a dose change. A labelled note with a number and a unit (“Max. 4 tablets/day”, “Total: 14 tablets”, “Strength: 500 mg”) is not one: the frequency and course of the first sentence are kept.

- **Holds and advice.** A hold (“Hold if HR < 60”, “Hold for two days”, “skip the morning dose before lab work”) and advice against another dose (“Do not take any extra doses”) leave the written course as it is: “Take 1 tablet BID x 30 days. Hold if HR < 60” suggests 60, as the 2026.08 parser did. A hold that names days or times of the schedule (“Skip on weekends”, “Hold dose between 10 pm and 6 am”) changes how many doses there are, so no frequency is saved and no quantity is suggested. A change of dose (“Increase to 2 tabs if needed”) does the same.
- **An amount before a bracket.** In “Take 500 mg (1 tablet BID) x 7 days” the bracket restates the mass in tablets, and the tablets are counted. A bracket that counts something else (“Apply 30 g (1 pump BID) x 7 days”) does not restate the mass, so nothing is counted.

Every input on which the parser answers differently from the 2026.08 parser is listed, with its reason, in the [behaviour ledger](sig-parser-behaviour-changes.md).

### Known limits

The suggested quantity is a suggestion the prescriber confirms; it is not a check of the directions. Nothing checks that every number in the dosing text was read. In “Take 1 tab 9 BID x 7 days” the dose read is 9, the “1” before “tab” is read by nothing, and 126 tablets are suggested. A check that withheld the suggestion in this case was tried and removed: it also withheld quantities on directions that were read correctly.

## Reading a schedule

`readSchedule` limits frequency matching to the administration clause on all routes. Recognized follow-up, monitoring and supply clauses can contain their own frequencies. For example, “every Monday for 4 weeks. Monitor blood pressure twice weekly” has no supported administration frequency code. “Daily for 7 days. Check blood pressure 2–3 times daily” has one daily administration. The parser also handles an inline supply count before a route, as in “dispense 30 tabs PO TID.”

A recognized administration interval such as “every 6 hours” or “once every two weeks” maps to an existing frequency code. The interval is excluded from the duration search. Recognized monitoring, storage and disposal notes cannot supply a course duration. An inline parenthesized supply note is masked before parsing so that later route and frequency text remain visible.

The parser checks frequency alternatives before matching a single frequency. “2 or 3 times a day,” “once or twice weekly” and “BID/TID” cannot supply one fixed count. For ordinary oral directions without OD the prescriber enters the quantity. In eye or OD directions the parser requests clarification. OD can designate the right eye or a daily frequency, so the site and the rest of the administration clause matter.

In “7 tablets (1 PO OD) x 7 days” and “7 tablets (daily dose: 1 tablet) x 7 days,” the leading count may describe the supply. The editor suggests no quantity and leaves the dose and frequency unset. When the parentheses contain only a frequency, as in “Take 1 tablet PO (OD) x 7 days,” the parser calculates seven tablets.

A single daily frequency cannot express “twice daily every other day” or “twice a day on Mondays and Thursdays.” The parser withholds both quantity and duration estimates for these schedules. The editor asks for clarification for eye or OD directions. A course starting Monday or a separate note to check pressure on Thursdays leaves a daily schedule unchanged.

## Converting a dose into a quantity

For a supported single step, multiply the maximum dose by the number of sites and the number of administrations. Daily rates use the stated number of days. For a weekly or monthly interval, `exactDispenseTotal` counts whole administrations starting on day one. Twice weekly uses two evenly spaced administrations per seven days. One drop in each eye every two weeks for seven days still requires two drops for the first dose. Keep fractional dose amounts exact until rounding up the final quantity.

When a daily rate is followed by a fixed number of treatment days per week and a whole number of weeks, `readSchedule` keeps the weekly day count separate from the course duration. “1 drop OU BID 5 days per week for 4 weeks” uses 2 × 2 × 5 × 4 = 80 drops and stores 4 weeks. The editor disables simple quantity and duration recalculations because the daily frequency code alone omits the weekly restriction.

A clock window restricts an interval. “Every 2 hours from 8 AM to 8 PM” cannot use the 12 daily administrations implied by Q2H. The parser withholds the automatic quantity and requests clarification for eye or OD directions. “Twice daily at 8 AM and 8 PM” still has two administrations. A window in a monitoring note applies only to monitoring.

The dose reader treats “1 to 2” and “1/2 to 1 1/2” as ranges, including the fraction in the upper bound. A range followed by a time unit such as minutes describes timing. For a daily limit below the computed maximum, the parser withholds the quantity and the editor disables automatic recalculation. For example, “Take 1 tablet every 6 hours as needed for 7 days. Maximum 2 tablets per 24 hours” retains a manually entered quantity of 14. “Do not take more than 2 tablets per day” has the same effect. A monitoring or dispensing note before the limit does not cancel it. A limit the parser cannot fully interpret also requires a manual quantity. Recognized schedules with exclusions, two different daily doses, or alternate course lengths also require manual review.

A dose the prescriber typed in units or IU is read only directly after “Take”, “Apply” or “Rub well in”, the three methods OSCAR 19 knew. “Take 12 units SC QHS x 30 days” stores a dose of 12 and suggests 360. “12 units SC QHS x 30 days”, “Inject 12 units QHS x 30 days” and “20 IU QHS x 30 days” store the route, frequency and duration, leave both dose fields at zero and suggest no quantity. Insulin and heparin are dispensed in mL, pens or vials, so a total of units is not a dispense quantity; OSCAR 19 left the dose and the quantity of these directions to the prescriber, and CARLOS does the same. A counted package or a volume is still calculated (“Inject 1 vial”, “Inject 0.5 mL”, “50 units (0.5 mL) SC QHS”). An oral strength in IU that the selected product converts into tablets or capsules (“1000 IU po daily” on a 1000 IU tablet) is not a typed dose and is still converted.

A stepped direction with a step written in units (“10 units SC QHS x 7 days then 12 units SC QHS x 7 days”) is saved as written. It is not refused for a missing dose, it gets no dose and no quantity, and its duration is the sum of the steps when every step states one. Whether typed unit doses should instead be kept and multiplied, as CARLOS did before PR #7327, is tracked for review in issue #7335.

The route alone does not determine the multiplier. `dispensingSites` uses the written dose allocation. For a four-week course at twice weekly, the following inputs all describe 16 drops.

| Written amount | Stored dose | Multiplier | Arithmetic |
| --- | ---: | ---: | --- |
| 1 drop in each eye, 1 drop in both eyes, or 1 drop OU | 1 | 2 | 1 × 2 × 28 × 2/7 |
| 1 drop in the right eye and 1 in the left | 1 | 2 | 1 × 2 × 28 × 2/7 |
| 2 drops total (1 in each eye) | 2 | 1 | 2 × 1 × 28 × 2/7 |
| 2 drops (split between both eyes) | 2 | 1 | 2 × 1 × 28 × 2/7 |

A count after the duration, as in “1 drop O.U. BID x7 days (28 drops total),” checks the whole course. A conflicting count requires clarification.

The taper reading in `SigParser` adds the exact totals of supported steps before rounding. A step that changes from each eye to a single named eye sets the site for subsequent steps that omit it. An unclear change such as “in the affected eye” requires clarification. A follow-up note after “then stop” does not start another step. A stored taper keeps the first step's structured dose and frequency. Applying them to the entire duration would give a different result.

For a quantity edit, `wholeDurationUnits` uses the same site count and rounds down to whole duration units. For a periodic schedule only complete doses contribute to the duration. The example above yields four weeks from 16 drops. A stated course takes precedence over this estimate. The card skips the ordinary count-based estimate for as-needed orders, a dispensing unit or incomplete dose bounds.

## Reopening and saving

- [WriteScript.jsp](../../src/main/webapp/WEB-INF/jsp/rx/WriteScript.jsp) renders `RxUtil.quantitySuggestionSites` as `data-dispensing-sites`. A value of 1 or 2 supplies the multiplier. Zero withholds a single-schedule suggestion for a taper or unclear directions. It never multiplies a dose by zero.
- `refreshSuggestedQuantity`, `calcQty` and `useQtyMax` share `suggestedQuantityFor`. The browser uses the exact recorded dose while the value is unchanged, then uses the edited dose. `ceilDispenseQuantity` applies the multiplier before the final division using integer arithmetic. Opening the editor leaves the recorded quantity in place. A package or time unit that differs from the administered unit disables automatic replacement.
- Editing the free text, appending an instruction or switching between one and both eyes invalidates the suggestion and disables automatic replacement. The editor writes “in each eye” for a per-eye dose and “total for both eyes” for a shared drop count so the allocation survives reopening.
- The legacy form includes the product heading and dispensing footer. `RxUtil.trimSpecial` removes recognized generated text before schedule validation. The server still checks the full text for dispensing conflicts. `updateAndPrint` checks the other prescriptions in the same submission before persistence.
- `eyeDirectionClarification` checks each dosing step and any recognized drop allocation or course total. A failed check returns HTTP 400 with `AMBIGUOUS_RX_DIRECTIONS` and a message. Correct the written directions. A manual quantity does not bypass that check. A stale staged calculation is a separate HTTP 409 case covered in [RX recovery](release-2026.08-recovery.md).

## Regression checks

Run from the repository root with the project's Java 25 and Node 22 toolchains.

```sh
mvn -Dtest=RxUtilInstrucParserUnitTest,RxUtilOralDirectionsUnitTest,RxUtilEyeDirectionsUnitTest,RxPrescriptionDataDoseDisplayUnitTest,RxWriteScript2ActionCardCorrectionUnitTest test
node --test scripts/rx-legacy-editor-form.test.js scripts/rx-card-calculation-order.test.js
```

The oral tests pair written doses with hand-counted schedules and check the dose bounds, course and final count. The eye tests vary site wording, administration frequency and trailing notes independently. The expected counts come from the examples in the tests. These synthetic examples check parsing and arithmetic. They do not assess the clinical suitability of a dose.

For a manual check with synthetic data, open a prescription with “Instill 1 drop in each eye twice weekly x 4 weeks.” Verify that reopening, applying the suggested maximum and previewing the prescription all retain 16. Repeat with the allocated total from the table. Change the per-eye dose to 2 and expect 32. Change the site and confirm the previous suggestion clears. Finally, try “1 drop OD 2 or 3 times a day for 7 days” on a second card. The combined save should stop before either prescription is issued.
