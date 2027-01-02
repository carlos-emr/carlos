<!-- SPDX-License-Identifier: CC-BY-4.0 -->
<!-- Copyright (c) 2026 CARLOS Contributors -->

# Prescription quantity calculation

This guide covers the prescription card in CARLOS 2026.08. It is for developers and testers working on directions, quantity suggestions and save validation. The [prescriber's guide](prescribing-quantities.md) describes the controls and example orders.

## From a card edit to a staged prescription

1. [prescribe.jsp](../../src/main/webapp/WEB-INF/jsp/rx/prescribe.jsp) calls `parseIntr` when the instructions change and `updateQty` when the quantity field loses focus. [SearchDrug3.jsp](../../src/main/webapp/WEB-INF/jsp/rx/SearchDrug3.jsp) sends the corresponding `parseInstructions` or `updateQty` request.
2. [RxWriteScript2Action.updateDrug](../../src/main/java/io/github/carlos_emr/carlos/prescript/pageUtil/RxWriteScript2Action.java) checks the patient, card revision and calculation sequence. It calculates on a copy before applying the result to the staged prescription. The browser guards against replacing newer typing with an older response.
3. [RxUtil.instrucParser](../../src/main/java/io/github/carlos_emr/carlos/prescript/util/RxUtil.java) reads the instructions into the dose bounds, method, route, frequency, duration and as-needed flag. The original directions remain available for review.

What the card then does with its quantity depends on the directions and on who chose the number it shows, never on the order of the edits. `Prescription.isQuantitySuggested()` records who chose it. CARLOS chose a calculated count and the prescriber's default quantity. A number that was typed, or carried from a favourite or an earlier prescription, is the prescriber's. [StagedSigCalculator](../../src/main/java/io/github/carlos_emr/carlos/prescript/pageUtil/StagedSigCalculator.java) applies the rules.

| Result of reading the instructions | Number CARLOS chose | Number the prescriber chose |
| --- | --- | --- |
| A quantity can be calculated | Replaced by the calculated quantity | A prescriber-typed quantity (or a carried renewal whose prior number disagreed with its old directions) stays with the notice “Check the quantity: the directions come to {0}.” A carried renewal whose prior number matched its old directions is updated to the new count with “Quantity updated (was {0}).” |
| Only the length of treatment is missing | The default quantity comes back, with the notice “Default quantity: no length of treatment.” The field is blank if there is no default | Stays, without a notice (a matching carried renewal falls back to the default or blanks) |
| Anything else is missing or unclear | The field is emptied, with a notice such as “Quantity not calculated: no clear dose.” | Stays, with the notice “Check the quantity, not calculated: …” (a matching carried renewal is emptied) |
| An eye direction is ambiguous or a dose has conflicting frequencies | As above, and the question must be answered before the prescription is saved | As above, and the question must be answered before the prescription is saved |

A notice never blocks saving. A blank quantity is stored as no quantity and the prescription is printed without a “Qty:” line. The reason is a [NoQuantityReason](../../src/main/java/io/github/carlos_emr/carlos/prescript/sig/NoQuantityReason.java), and its wording is in the language files under `WriteScript.noQuantity.*` and `WriteScript.quantityNotice.*`. A custom note, blank instructions and a quantity with a dispensing unit such as `1 bottle` get no notice, and such a quantity is never changed.

An automatic quantity update on load or blur keeps any warning about a mismatch. For a new prescription an absent previous amount or zero default leaves room for the next calculated count. A prescriber who deliberately clears the field keeps it blank.

The save check also compares the proposed quantity with an explicit written order. For example, on a tablet card with a single fill, “Take 1 tablet daily for 60 days. Dispense 60” cannot be issued with a quantity of 30. The same course without a written dispense count gives a review notice for 30. Inferring a missing unit requires a recognized tablet or capsule form and a complete course that confirms the written count. A fractional dose label such as “Qty: 1/2 tablet” can describe one dose. An explicit dispensing verb such as “Dispense 1/2 tablet” identifies a pharmacy order.

The `parseInstructions` / `updateQty` JSON response returns the staged calculation fields (`calculationSequence`, `method`, `takeMin`, `takeMax`, `duration`, `frequency`, `route`, `durationUnit`, `prn`, `calQuantity`, `unitName`, `priceQuantity`, `policyViolations`, `quantityNotice`, plus `clearCalculatedQuantity` when a calculated count is emptied). `calQuantity` is the number to show (`"0"` tells the page to keep its current number; `clearCalculatedQuantity: true` with `calQuantity: ""` clears it). The request's `quantityTyped` tells the server that the number in the field was typed, even if it equals the default or its own request is still on the way. [rx-sig-card.js](../../src/main/webapp/share/javascript/rx-sig-card.js) guards updates by `calculationSequence`. See also [dispensing units and staged edits](release-2026.08-recovery.md).

### Daily counts and release intervals on ReRx

A written count such as `q4 times per day` means four administrations a day (QID). The joined form `q6times per day prn` means up to six a day as needed. The parser requires an explicit daily count for this spelling. It reads `q4h` as every four hours and leaves `q4` alone unresolved.

A renewal with a quantity of `7 days` keeps that unit when the directions change to `1-2 tab po q4 times per day mitte 7 days`. When a schedule is already present, `mitte 30 days q28 days` supplies 30 days at that schedule. The 28-day release interval stays in the written directions. It does not schedule an automatic refill. For one tablet four times a day, the card updates a carried 240 to 120 and shows the previous quantity. A quantity typed on the renewal remains under the prescriber's control.

### Course dates, package size and later fills

For a taper, an explicit total includes the earlier steps. Three tablets on day one, two on day two and one daily from day three for a total of ten days gives 13 tablets. An inclusive end on day twelve gives 15. If the last step of that French taper says only `pendant 10 jours`, the card clears a calculated quantity and asks for review. The prescriber can enter a quantity and keep the original directions.

For overlapping steps, the parser counts both doses when the addition is explicit. Morning doses on days 1–3 **plus** evening doses on days 2–4 give six doses over four days. A written daily maximum still applies to the days with both doses. If one tablet daily follows those six doses, a quantity of ten covers eight days.

A rest day counts toward elapsed time in each repeated cycle. In `1 tab daily days 1-2, rest day 3, repeat this cycle twice more. Then 1 tab daily x 5 days`, the first phase supplies six tablets over nine days. The next phase adds five tablets over five days. The result is **11 tablets over 14 days**. An explicit `x 3 cycles` includes the initial cycle. A later step without a clear boundary or an unresolved repeat period leaves the calculation open for review.

A bottle size such as `flacon de 60 mL` gives no dose by itself. A separate `1 mL par jour pendant 3 semaines` gives 21 mL. A typed quantity such as `1 bottle` stays in place. For a scheduled course such as `1 sachet le soir 1 mois à renouveler 1 fois`, the suggestion covers the first 30 sachets. No refill is created.

Before removing a product name, the parser checks recognized headings against each other and the selected product. `Lasix Norvasc` and a Norvasc instruction on a Lasix card prompt review. `Lasix Furosemide` names the same ingredient. A manual quantity stays available for review.

The offline index comes from the [DrugRef snapshot](../../database/mysql/development-drugref.sql) at build time. It uses exact, unambiguous single-ingredient names for human products, with a few French aliases. A shared name or ingredient stem cannot prove dose or strength equivalence. Unknown names, combinations and products introduced after the snapshot need a prescriber check. Always confirm the product against the original directions.

### When the product changes

The table above applies to an instructions edit. For a product-only edit, both custom renaming and catalogue conversion use the original directions without the old generated heading or footer. The server clears old product metadata and calculates the new dose and quantity together on a copy. A generated count can change or disappear. A recorded or typed quantity, including one equal to the previous suggestion, stays for review. A manual dose correction also requires review. The card publishes the calculation with its sequence so a stale response cannot replace a newer edit.

The parser requires compatible measures. IU and mass cannot be compared using a free-text ingredient name. When an edit removes a known strength, the staged prescription remembers that the strength is required for a calculated count.

## How the directions are read

`RxUtil` hands the directions and the product's form, strength, dispensing unit, names and catalog route/ATC hint to the SIG parser in [`prescript.sig`](../../src/main/java/io/github/carlos_emr/carlos/prescript/sig/package-info.java). The [SIG parser guide](../sig-parser.md) explains how it reads and counts, lists every reason for giving no quantity with an example, and tells a developer how to teach it a new wording. The [behaviour ledger](sig-parser-behaviour-changes.md) lists, decision by decision, where it answers differently from release 2026.08.

The suggested quantity is a suggestion that the prescriber confirms; it is not a check of the directions. It counts what is administered, not packages: how many bottles hold 28 drops, or how many tubes 56 g, stays with the prescriber.

## From quantity to length

The quantity is the highest dose, times the number of places, times the number of administrations, added up over the steps with exact rational arithmetic. Inferred quantities of counted forms (tablets, capsules, drops, puffs, patches, suppositories) round up once at the end. An explicit fractional dispense order keeps its exact value when it fits the card’s six decimal places. Otherwise the suggestion stays blank. Measured volumes (`mL`) and weights (`g`) keep their exact terminating decimal (Decision 7, `suggestedQuantityText`). The number of places comes from the words, not from the route. For a four-week course at twice weekly, all of these describe 16 drops.

| Written amount | Stored dose | Multiplier | Arithmetic |
| --- | ---: | ---: | --- |
| 1 drop in each eye, 1 drop in both eyes, or 1 drop OU | 1 | 2 | 1 × 2 × 28 × 2/7 |
| 1 drop in the right eye and 1 in the left | 1 | 2 | 1 × 2 × 28 × 2/7 |
| 2 drops total (1 in each eye) | 1 | 2 | 1 × 2 × 28 × 2/7 |
| 2 drops (split between both eyes) | 2 | 1 | 2 × 1 × 28 × 2/7 |

When the prescriber edits the quantity, the calculation runs backwards through `SigParser.lengthCoveredBy` and `SigDispense` (bridged by `RxUtil.wholeDurationUnits` and `RxUtil.findDuration`), using the same number of places and rounding down to whole duration units. For a periodic schedule only complete doses contribute to the duration, so 16 drops of the example above last four weeks. A stated course takes precedence over this estimate. The card skips the estimate for as-needed orders, a dispensing unit or incomplete dose bounds. `SigDispense` decodes standalone saved frequency codes directly through `ScheduleParser` and `ScheduleCombiner`.

A written number of scheduled doses includes the day of the last dose. For example, five doses eight hours apart end 32 hours after the first dose, on day two. Without a stated dose count, a supply of five tablets at one every eight hours covers one complete day.

For as-needed directions with a rolling maximum, each dose must fit the dose range and every window must meet the limit. With two to three tablets daily as needed for eight days and at most four tablets in any seven days, the most the patient can take is six tablets, three on each of days one and eight. A seventh tablet would require a dose below the stated minimum or a seven-day window above the maximum. When the parser cannot verify that a total respects both the dose spacing and the limit, it leaves the suggestion blank.

For one drop in each eye twice a day, a maximum of two drops **per eye per day** permits all four drops. “Two drops in each eye per day” and “deux gouttes par jour dans chaque œil” express the same per-eye limit. A maximum of two drops **per day** counts both eyes together and conflicts with the directions. A maximum of two drops **per administration** includes both eyes at each administration. “Maximum two drops at once” has the same meaning. The same distinction applies to ears and nostrils. A shared amount without a clear allocation needs review. A limit naming a particular side also needs review and leaves the prescribed sites intact.

The limit alone cannot tell the card which eye to treat. For example, “1 drop BID” with a limit “in each eye” needs review. If the directions specify the right eye and exclude the left, the card counts only the right eye. If the directions specify both eyes and exclude the left, clarify the conflict before issuing the prescription.

“Skip the left eye on day 2” changes only part of the course. The card quotes the omission and leaves the quantity for review. A second time window on the same limit also needs review. A separate, contradictory maximum still requires clarification before issue.

For one tablet daily for two days then two tablets on the third day, a maximum of two tablets **per phase** permits all four tablets. A two-tablet **course** limit conflicts with that order. The card checks a phase limit separately only for bounded, successive steps. Other windows continue across the change of dose. A repeat, parallel step or unclear phase boundary needs review. The card never reduces a mandatory dose to meet a limit.

In the shorthand `1 tablet daily x 2 days then 2 on day 3`, the last count inherits tablets. This interpretation requires a single preceding daily tablet or capsule schedule and the immediately following day. Check the whole text when reviewing these orders. English and French quantity notices highlight exact disputed excerpts that still occur in the current directions.

See the [engineering examples and limitations](sig-engineering-audit.md) for the current readings and assumptions awaiting clinical review.

When deciding whether refills cover a fixed course, the card compares the combined supply with the whole weekday pattern. For example, one tablet on Mondays and Thursdays over 13 weeks uses 26 tablets. Two fills of 13 cover the same course even though each fill ends partway through a week.

For a taper the card stores the first step's dose and frequency with the length of the whole course, and does not recalculate from them.

A saved weekly rate loses the identity of the treatment days. For a partial week the parser uses the weekday written in the directions as day one. It never infers it from the date the prescription is issued. When that information is needed and missing, the quantity stays open. For a calendar-dependent schedule, the inverse calculation requires an unchanged frequency and dose and an exact number of complete weeks.

## Reopening and saving

The active prescribing flow uses [SearchDrug3.jsp](../../src/main/webapp/WEB-INF/jsp/rx/SearchDrug3.jsp) and the prescription card. After Save and Print, the retained card keeps the editable directions separately from the issued prescription text. A correction to the quantity or repeats cannot turn an old printed footer into new dosing instructions. A fresh directions edit replaces that retained text.

The retired full-page editor remains in the source for compatibility tests. [WriteScript.jsp](../../src/main/webapp/WEB-INF/jsp/rx/WriteScript.jsp) and [rx-legacy-sig.js](../../src/main/webapp/share/javascript/rx-legacy-sig.js) exercise legacy previews. A request from the old form with `action=updateAndPrint` goes through `RxWriteScript2Action.reconcileRetiredSave` for receipt recovery. That request cannot apply submitted edits.

- `StagedSigNoticeFormatter.saveBlockerMessage` combines `RxUtil.eyeDirectionClarification` (checking each dosing step and recognized drop allocation or course total) and `RxInstructionPolicy.checkInstructions` (clinic forbidden-abbreviation rules). Unchanged renewals from an issued prescription (`CardOrigin.RENEWAL_FROM_ISSUED` at `calculationSequence == 0`) are exempt until edited; newly staged Favorites (`CardOrigin.FAVORITE_TEMPLATE`) are always validated. A failed check returns HTTP 400 with `AMBIGUOUS_RX_DIRECTIONS` and a message. Correct the written directions. A manual quantity does not bypass that check. A stale staged calculation is a separate HTTP 409 case covered in [RX recovery](release-2026.08-recovery.md).

## Regression checks

Run from the repository root with the project's Java 25 and Node 22 toolchains.

```sh
mvn -Dtest='*ParserUnitTest,Sig*UnitTest,ExactAmountUnitTest,MisspeltWordsUnitTest,ProductUnitTest,RouteResolverUnitTest,ScheduleUnitTest,SpellingUnitTest,RxUtil*UnitTest,StagedSig*UnitTest,RxPrescriptionDataDoseDisplayUnitTest,RxWriteScript2ActionCardCorrectionUnitTest' test
node --test scripts/rx-legacy-editor-form.test.js scripts/rx-card-calculation-order.test.js scripts/rx-sig-card.test.js
```

- The tests of the parser itself are listed in the [SIG parser guide](../sig-parser.md#tests).
- The oral tests pair written doses with hand-counted schedules and check the dose bounds, course and final count. The eye tests vary site wording, administration frequency and trailing notes independently.

These synthetic examples check reading and arithmetic. They do not assess the clinical suitability of a dose.

For a manual check with synthetic data, enter “Instill 1 drop in each eye twice weekly x 4 weeks” on the prescription card. Confirm a quantity of 16 drops. Review the preview, then reopen the saved prescription and verify that both the instructions and quantity are preserved.
