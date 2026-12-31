<!--
  SPDX-FileCopyrightText: 2026 CARLOS Contributors
  SPDX-FileCopyrightText: 2022 Ali Can Kocabiyikoglu, François Portet, Prudence Gibert, Hervé Blanchon, Jean-Marc Babouchkine and Gaëtan Gavazzi
  SPDX-FileCopyrightText: U.S. Food and Drug Administration, no copyright claimed
  SPDX-License-Identifier: AGPL-3.0-or-later AND CC-BY-4.0 AND CC0-1.0
-->

# Which dose does a phrase modify?

**Engineering proposal for [#7634](https://github.com/carlos-emr/carlos/issues/7634).** For current behaviour see the [SIG parser guide](../sig-parser.md). The examples below are unscored hypotheses. Give independent reviewers only the [review sheet](sig-review-sheet.md). Clinical review, including any new reason to prevent issue, is pending through [#7628](https://github.com/carlos-emr/carlos/issues/7628).

A course can add up to 42 tablets in either 21 or 28 days. Showing 42 would conceal a disagreement about what to take in week one. Resolve the schedule, dose, product, site, conditions and units **before** comparing totals. Always keep the original directions and a manually entered quantity.

## Two decisions for each reading

| Evidence after checking every affected step | Proposed result | Action on a new or edited card |
| --- | --- | --- |
| One complete schedule, compatible units, all mandatory doses satisfy the limits | **Fixed** course amount, `atMost=false` | **N** — no question, allow save |
| Use can vary, but a maximum is attainable within every applicable limit and can be labelled clearly | **Bound** shown as “at most”, `atMost=true` | **N** — allow save with the qualifier visible |
| A missing or disputed detail affects meaning, or no safe amount can be represented | **Withhold** the suggestion, `atMost=false` | **Q** — quote the disputed words and ask for review. Allow save with a manual or blank quantity |
| An independent save check fails, even after manual entry | Withhold a disputed calculation | **B** — ask for correction and prevent issue until resolved |

Use the action column in each example independently of the number. Retain existing checks for conflicting frequencies on one dose, reversed ranges, qualifying eye ambiguities and explicit dispensing discrepancies, plus clinic policy. A B takes precedence over Q or N. A Q never certifies an order as safe. Refer proposed changes to the blocking threshold to the prescribing safety lead. Preserve the [unchanged renewal and favourite rules](prescribing-quantity-calculation.md#reopening-and-saving).

Set `prn` for use as needed, even when no bound is possible. Unless marked, examples are scheduled (`prn=false`). If PRN status itself is disputed, retain the uncertainty and ask instead of asserting scheduled use. Today `ParsedSig.atMost` describes PRN bounds. Labelling other bounds, representing unknown PRN and carrying these distinctions through the card require design approval and integration work. Withhold if a consumer would show a bound as fixed.

For example, highlight **“et 1 comprimé le matin pendant 3 semaines”** in PX-0409 and ask “Does this morning dose start on day 1 or after the first week?” In French, “Cette prise du matin commence-t-elle le premier jour ou après la première semaine ?” Highlight the original span, including the negation or condition, in the editor. Clear stale calculated values and disputed derived fields. Never replace the text with the selected reading or silently choose the last phrase.

## Keep the deterministic stages

| Existing structure | Information to retain or add |
| --- | --- |
| `SigText`, `SigLexer`, `SigToken` retain text and normalize words and numbers | Map token offsets in normalized text back to the original input. Retain spans through phrase merging, spelling changes, translation and product removal. Preserve language evidence per phrase for mixed text |
| `SigPhraseParser` recognizes `Joint`, `DayHeader`, `StartDay`, `Course`, `Divided`, `OnCondition`, `AsNeeded`, `Stop`, `Maximum` and doubts | Retain the action, polarity, condition text, target candidates, unit basis and validity window. Keep qualifiers even in remarks. Distinguish an unknown target from a global one |
| `SigStepComposer` builds `SigReading.Step` and `TimedDose` with schedule, site and shared amount | Extend the yes/no `alongside` distinction with explicit unknown boundaries, restatement, succession, concurrency and within-day order. Attach starts, ends, rest periods and modifiers to the affected doses or steps. Keep unresolved alternatives as a doubt |
| `ProductDoseResolver`, `CourseCalculator` and `MaximumDoseValidator` already convert, count and validate | Check actual timed events across steps before collapsing to a frequency code. Compare exact amounts in the same units. A course-wide list of maxima cannot by itself encode which site or step each governs |
| `SigAnswerComposer`, `QuestionResolver`, `ParsedSig` separate quantity, reason, question and flags | Carry disputed spans and scope to the card. Keep a daily total distinct from an administration amount. Never reconstruct a taper from its first frequency and total duration |

Attach a qualifier to the smallest **explicitly supported** target. A local phrase can modify an individual dose, a named site, a numbered step or a repeat. An explicit whole-course qualifier spans all relevant steps. Word order alone cannot settle competing targets. Apply the same rules to English, French and mixed phrases. If the stages cannot resolve a boundary or qualifier, propagate a doubt in the existing pass. Avoid guessing from punctuation, rescanning free text or enumerating unbounded combinations.

## Phases and time

PX numbers are line numbers including the header in the [pinned PxCorpus table](https://github.com/carlos-emr/carlos/blob/75114ad4de695ad7e886d31d71e5d68c020f3fe9/src/test/resources/prescript/sig/recorded/pxcorpus.tsv). See the review sheet for complete wording. All unnumbered examples and changes to source inputs are constructed. Calculations use the guide's 30-day month for comparisons.

Count numbered days inclusively. Day 1 is the stated start of treatment. “From day 3” includes day 3. A completed period followed by an explicit successor starts the next day unless a time or date says otherwise. Keep separate clocks for the overall course and the current step. Never compress a rest day, assume an unexplained gap is a rest, or extend a course to make up a missed dose.

| Case and disputed words | Readings, evidence and affected schedule | Proposed result | Action |
| --- | --- | --- | --- |
| PX-1072 `le matin puis` … `à midi puis` | Morning 2, noon 1, evening 2 tablets occupy distinct slots in the same day. Four weeks applies to the pattern | Fixed (2 + 1 + 2) × 28 = 140 tablets | N |
| PX-0935 `1 jour sur 2 pendant 2 semaines puis` | Four consecutive 14-day steps. One tablet on mornings 1, 3, …, 13, then 1, 2 and 3 each morning in the next steps | Fixed 7 + 14 + 28 + 42 = 91 tablets in 56 days | N |
| PX-0409 `et 1 comprimé` | 2 morning + 1 evening for 7 days, plus 1 morning for 21 days. Starting the latter on day 8 gives 28 days. Starting on day 1 gives 21 days with 3 each morning in week one | Withhold despite 21 + 21 = 42 tablets either way | Q |
| PX-1103 `2 applications par jour pendant 7 jours 1 application` | Two together or twice separately, then one daily for 14 days? Adjacency leaves the second start unresolved. Even 14 + 14 applications gives no ointment weight | Withhold amount and timing | Q |
| [FAERS line 24108](https://github.com/carlos-emr/carlos/blob/75114ad4de695ad7e886d31d71e5d68c020f3fe9/src/test/resources/prescript/sig/recorded/faers.tsv#L24108) `MAINTENA...` | Three loading doses 14 days apart, fourth after 30 days. Reference for the delay, maintenance interval, end and amount per dose need confirmation | Withhold. Four loading events cannot stand for the whole order | Q |
| PX-0054 `à partir du troisième jour` … `pour un total de 10 jours` | One tablet morning, noon and evening day 1, morning and evening day 2, once daily days 3–10 | Fixed 3 + 2 + 8 = 13 tablets | N |
| PX-0496 `tous les jours pendant 10 jours` | Same first two days. Ten more daily doses through day 12 give 15 tablets. Ten days overall give 13. Confirm the end, e.g. “du jour 3 au jour 12 inclus” fixes the last step | Withhold until scope is clear | Q |
| PX-1653 `3 ampoules par semaine` | Over 60 days starting Monday, three together every Monday gives 27 ampoules. One each Mon/Wed/Fri gives 24 + 2 = 26. Neither allocation is specified | Withhold. Even in full weeks the dose grouping matters | Q |
| PX-1090 `à renouveler 1 fois` | If a refill, one sachet nightly for 30 days goes in the first fill and another 30 in a separate fill. A combined supply needs explicit authorization | Fixed 30 sachets initially under the refill reading. Withhold if fill intent unclear | N / Q respectively |
| PX-1632 `aujourd'hui à renouveler dans 6 mois` | One injection today and a second event six months later. A scheduled event does not determine which packages to supply today | Withhold dispensing quantity. Confirm supply for the second event | Q |

### Constructed boundary tests

| Case and disputed words | Readings, evidence and affected schedule | Proposed result | Action |
| --- | --- | --- | --- |
| 1 tab each morning days 1–3. **Also** 1 at night days 2–4 | Overlap explicitly adds nights. Without “also”, conflicting replacement and addition readings need review if both fit | Fixed 6 tablets over 4 days with “also”. Withhold for unresolved overlap | N / Q |
| 1 tab daily days 1–2, **rest day 3**, repeat this cycle twice more | Three cycles, each with two treatment days. A missing day 3 instruction with uncertain continuation leaves a gap | Fixed 6 tablets over 9 days with rest. Withhold for an unexplained gap affecting dosing | N / Q |
| 1 tab **q8h for 36 h**, first at start | Count events in a half-open elapsed interval, at hours 0, 8, 16, 24 and 32. “Morning and evening for 36 h” without start time can include different slots | Fixed 5 tablets for q8h. Withhold for uncertain slots | N / Q |
| 1 tab **Mon and Wed** for 10 days | Start Monday gives days 1, 3, 8, 10. Start Thursday gives days 5, 7. Over 14 days either start gives four doses | Fixed 4 or 2 tablets with anchor. Withhold for 10 unanchored days. Fixed 4 over 14 days | N / Q / N |
| 1 comprimé **chaque matin tous les jours** x 7 days | A daily restatement. “Et 1 le soir” adds a separate evening tablet. “Pas tous les jours” contradicts daily use | Fixed 7 tablets, fixed 14 with evening, withhold on conflict | N / N / B |
| 1 tablet today, **repeat once tomorrow** in this fill | A mandatory second dose supplied now. “Repeat once if needed tomorrow” makes only that dose optional. “Repeat as directed” leaves timing and count open | Fixed 2 tablets, bound 2 with PRN repeat, or withhold | N / N / Q |

Keep the affected weekdays, recurrence origin and times even when an unknown calendar date leaves the count invariant. Never substitute the issue date. For alternating weeks, require the active week when it affects the answer. Treatment resumes only after the specified rest. Evaluate limits across midnight and across the restart.

## Conditions, omissions and warnings

For each clause record **who acts, what they do or must avoid, under what condition, to which dose or site, and for how long**. A symptom in an indication, an instruction to monitor it and a signal to take a dose have different effects. A trigger for starting a course does not automatically recur at every dose.

| Case and disputed words | Readings, evidence and affected schedule | Proposed result | Action |
| --- | --- | --- | --- |
| PX-0693 `en cas d'angoisse` and PX-0291 `en cas d'angoisse gênante` | Both describe 1 tablet morning and evening for 90 days. If symptoms trigger a full course, 180 tablets are scheduled once started. If each dose depends on need, at most 180 are possible, PRN true | Withhold while the target is unresolved, PRN unknown. Fixed 180 after confirmed initiation only, bound 180 for confirmed per-dose PRN | Q → N on resolution |
| PX-1694 `en 1 seule prise en cas de besoin` | A single bedtime tablet when needed each night for 90 days differs from one tablet once in the whole course | PRN true in both. Withhold until scope is clear, then bound 90 or 1 tablet respectively | Q → N |
| PX-0891 `maximum 4 comprimés par jour en cas de douleur` | A daily ceiling during two weeks gives neither the rescue dose nor its spacing | Withhold, PRN true. Do not suggest 56 tablets | Q |
| 1 tab each morning x 7 days. **If dizzy, call** / **hold the day 1 dose if dizzy** | Monitoring does not change a dose. The conditional hold can remove one dose, with no later catch-up | Fixed 7 tablets / bound 7 tablets, both PRN false | N / N |
| 1 tablet **after each event** for 2 days | Event count unknown. Adding “as needed, at most twice per day” limits optional event doses | Withhold without a limit. Bound 4 tablets with explicit cap and PRN | Q / N |
| 1 drop in right eye BID x 7 days. **Avoid left eye** / **avoid right eye** | Excluding the other eye adds nothing. Excluding the treated site contradicts the dose | Fixed 14 drops / withhold for site conflict | N / B |
| 1 tab daily x 7 days. **Pharmacy to call if unavailable** / **Dispense 10 tablets** | Supply advice has no dosing effect. A single explicit fill of 10 conflicts with 7 | Fixed 7 tablets / withhold and reconcile | N / B |

PX-0693 and PX-0291 differ in more than condition position. Move only `en cas d'angoisse` around `prendre 1 comprimé le matin 1 comprimé le soir pendant 3 mois` and remove it for a scheduled control (fixed 180 tablets, N). Test explicit start-only and per-dose versions too. Require the same interpretation for equivalent positions, or the same doubt. Preserve the complete wording through editing and export. The reported 180 for PX-0693 with both flags false is a qualitative review **within** the 519 matches below.

### Four-week conflict tests

Append each constructed ending to `Take 1 tablet daily x 4 weeks.` The first six endings each gave 28 without a question at the pinned revision below. Keep the [existing stop controls](https://github.com/carlos-emr/carlos/blob/75114ad4de695ad7e886d31d71e5d68c020f3fe9/src/test/java/io/github/carlos_emr/carlos/prescript/sig/SigStopInstructionUnitTest.java) alongside them.

| Case and disputed words | Readings, evidence and affected schedule | Proposed result | Action |
| --- | --- | --- | --- |
| `Skip every other dose` / `Omit every second dose` | Taking day 1 and skipping even days throughout gives 14 tablets. Starting omissions after two weeks instead gives 14 + 7. Reversing parity also changes timing | Withhold until the first omitted dose and affected interval are known | Q |
| `Hold the first week` / `Hold the last week` | Within a fixed 28-day window, treat days 8–28 or 1–21 respectively. Delaying the start or making up doses could retain 28 administrations | Withhold until window confirmed. Fixed 21 tablets only if seven doses are explicitly omitted | Q → N |
| `Stop tomorrow` / `Discontinue today` | Require a reference date, last included dose and reconciliation with four weeks. Stopping before versus after today's dose changes the count | Withhold quantity and disputed end | Q |
| `Skip weekends.` / `If symptoms improve, skip weekends.` | Remove eight weekend doses unconditionally or leave all 28 possible if symptoms never improve | Fixed 20 tablets / bound 28 tablets, PRN false. The latter currently lacks the bound flag | N / N |
| `Stop after the first week` | Seven days contradict four weeks. This is a permanent end, unlike a hold | Withhold quantity and duration. Repeat with 1 drop OU daily for the eye taper check | Q / B for eye conflict |

### Limits and phase crossings

Require an explicit denominator. Compare per administration before aggregating, per site before multiplying, per calendar day on the relevant local date, and over **every** rolling window of the stated length. A dose exactly one window earlier falls outside. A phase limit resets only at its explicit boundary. A course limit includes all phases. Include concurrent, scheduled and optional doses in the affected set. If times or units prevent validation, withhold and ask. Never reduce a mandatory dose to make a limit fit.

| Case and disputed words | Readings, evidence and affected schedule | Proposed result | Action |
| --- | --- | --- | --- |
| PX-0561 `avec 4 gélules maximum par jour` and PX-0564 `maximum 4 gélules par jour` | One capsule on days 1, 3, 5, 7 then one morning, noon and evening on days 8–10. Neither phase exceeds four per calendar day. Test both positions with identical wording and an explicit course-wide target | Fixed 4 + 9 = 13 capsules with confirmed scope. Withhold if the affected phases remain disputed | N / Q |
| 3 capsules day 1 at 22:00 then 2 day 2 at 06:00. **Maximum 4** | Per calendar day both fit. In any 24 hours, 5 in eight hours violates the cap. At 22:00 on day 2 the first event would fall outside. Put each cap before and after the same steps | Fixed 5 capsules for calendar days or events 24 h apart under rolling cap. Withhold on rolling violation or missing denominator | N / Q |
| 1 drop per eye BID x 1 day. **Maximum 2 drops** | Per eye per day both fit, as does a cap of two per administration across eyes. Two overall per day conflicts | Fixed 4 drops for either compatible cap. Withhold for explicit daily conflict | N / B |
| 1 tablet daily x 2 days then 2 on day 3. **Max 2 tablets** | Each phase fits two per phase. Four exceeds two per course | Fixed 4 tablets for explicit phase limit. Withhold for course conflict | N / Q |

For optional use, show only a feasible maximum. For example, 2–3 tablets once daily as needed over eight days with a maximum of four in any seven days permits three on days 1 and 8 (bound 6 tablets, PRN true, N). Adding a dose between them would exceed a window unless both endpoints fell to two, giving at most six again.

## Dose and unit interpretation

Keep the selected product and each ingredient's strength separate from the dose, site multiplier,
course total and package label. A bare numeral needs a dose position and one defensible unit.
Test the recorded wording with no selection, with a compatible selection and after changing the
form, strength or product. A matching label can support a count only if the ingredient basis agrees
and no competing amount remains. An explicit count can stand alone if nothing contradicts it.
Invalidate a derived conversion on reselection, retain the manual quantity and unit, and preserve
`requireKnownStrength` when a product edit removes a known strength.

The product variations and rows marked “Constructed” are synthetic. PRN is false throughout this table.

| Case and disputed words | Readings, evidence and affected schedule | Proposed result | Action |
| --- | --- | --- | --- |
| PX-0524 `corvasal coversyl 5 milligrammes 1 comprimé` | One tablet each morning before food for three months suggests 90 tablets using 30-day months. Two apparent names compete even if the selection matches one. | Withhold with neither, either or a conflicting product. Fixed 90 tablets only after the prescriber resolves identity and strength. | Q → N |
| PX-1010 `500 milligrammes 1 par jour` | Is 500 mg the strength and 1 a tablet each day for seven days? Test a matching 500 mg tablet with the count confirmed. A 250 mg tablet would require two to make 500 mg. | Fixed 7 tablets if confirmed. Withhold for missing evidence, conflicting strength or solution. | N / Q |
| PX-1073 `125 milligrammes 2 le matin 1 à midi 2 le soir` | With a verified matching product and counts, morning, noon and evening give (2 + 1 + 2) × 28. Check the ingredient basis of 125 mg before using a combined strength. | Fixed 140 tablets for a confirmed tablet example. Withhold for unknown unit, conflicting strength or solution. | N / Q |
| PX-0542 `lavage des yeux 2 application matin et soir` | Two applications shared or two per eye, twice daily for 14 days, could mean 56 or 112 applications. Neither gives a wash volume. | Withhold. Resolve allocation and measure. | Q |
| Constructed `2 drops split between both eyes BID` / `2 drops in each eye BID` / `2 drops OD`, all for seven days on an ophthalmic product | Shared × 14 or per eye × 2 × 14. Without a separate frequency, OD can specify site or frequency. | Fixed 28 drops / fixed 56 drops / withhold. Never infer mL. | N / N / B |
| PX-1395 `flacon de 60 millilitres 1 millilitre par jour` | Verify 60 mL labels the bottle and 1 mL is the daily dose for three weeks. A pharmacy order for one bottle is a separate field. | Fixed 21 mL used if roles are clear. Withhold if the two amounts compete. Preserve an entered package quantity. | N / Q |
| PX-1215 `1 dose par jour` | Seven daily administrations lack an amount and unit. Likewise, constructed `apply cream BID x 7 days` gives 14 applications without grams per application. | Withhold both. No tablet, gram or tube count follows. | Q |
| PX-1575 `100 milligrammes par millilitres 1 milligrammes par prise` | Verify concentration independently. Even a match gives 0.01 mL per administration, below the 0.05 mL minimum in `UnitCount.isMeasurableVolume()`. | Withhold. Three doses daily for 30 days would total 0.9 mL but each converted dose must pass first. | Q |
| Constructed `300 mg/day in 3 divided doses` / `300 mg/day divided TID`, both for ten days on 100 mg tablets | Record 300 mg daily, three administrations and any explicit frequency separately. Neither phrase specifies the individual portions. | Fixed 30 tablets if the daily amount alone determines supply. With `max 100 mg per dose`, withhold until portions are clear. Explicit `100 mg TID` meets that cap. | N / Q / N |
| Constructed insulin `10 units SC daily if glucose above 10 mmol/L x 7 days` | The threshold qualifies each administration. Each conditional dose is 10 units, up to seven events. The activity is known even when product conversion fails. | Withhold. No inferred mL, pens or vials. Keep the condition distinct from an as-needed order. | Q |

Today the two uncapped divided examples can yield `3 OD` and `1 TID` respectively. Verify both chart text
and CDS output. A daily total must never appear as one administration. Retain the division count
and original directions. Leave unsupported per-dose fields empty. For insulin, preserve the
written units and condition even when `takeMin` and `takeMax` are unset. Check `Dosage`,
`DosageUnitOfMeasure`, `Frequency`, recorded directions, pharmacy instructions and quantity independently in
`CdsExportNativeMedicationMapper` and the resulting CDS 5.2 XML. A zero, concentration or vial count cannot stand in for a dose.

**Constructed arithmetic checks.** Use `ExactAmount` throughout. For splittable tablets,
`1/2 tablet each morning and 1 1/2 each evening x 3 days` gives a fixed 6 tablets (N).
Half a tablet alone daily for three days uses 1½ tablets and rounds up once to a fixed 2 (N).
`1,5 mL BID x 3 days` gives a fixed 9 mL (N). Keep exact terminating mL and g in
`suggestedQuantityText`. Convert mass to volume only with compatible ingredient, dimensions and
verified concentration. Never infer an activity-to-mass ratio. For `1–2 tablets daily x 7 days`,
retain both ends and show the supply maximum of 14 tablets (bound, PRN false, N). Reversing
the range to `2–1` withholds and blocks (B).

A 100 mg per-dose cap leaves only 100 + 100 + 100 mg mathematically possible for the divided examples. It does not authorize writing those portions into the chart. A 90 mg cap is impossible (3 × 90 < 300). A 150 mg cap permits several splits but cannot verify which was intended. Withhold and ask in both cases (Q). At the pinned revision, appending `Maximum 100 mg per dose` gave `OVER_MAXIMUM` for “in 3 divided doses” and 30 for “divided TID”. Keep this discrepancy visible for review.

## Baseline and review procedure

The documentation change and [75114ad4de6](https://github.com/carlos-emr/carlos/commit/75114ad4de695ad7e886d31d71e5d68c020f3fe9) produced identical results on JDK 25. Replay each `recorded/` row with `ProductContext.EMPTY`, keyed by file and line after verifying identical directions. Compare the complete `ParsedSig` and the `SigReading` from the same lexer, phrase and step stages. The [recorded test](../sig-parser.md#tests) checks the stored subset. The extra comparison covers flags, units and steps missing from that subset.

| Development sample | Inputs | Numeric | Withheld | PRN | At most | Save blocker | Changed answers or steps |
| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| PxCorpus (French prompted speech) | 1,727 | 527 | 1,200 | 9 | 2 | 2 | 0 |
| FAERS (language unassigned) | 27,978 | 76 | 27,902 | 665 | 0 | 14 | 0 |

There were no added, removed or changed numbers to inspect. Timing, units, bounds, questions and blockers also had zero changes in every subset. This says nothing about clinical correctness. In the [earlier engineering replay](https://github.com/carlos-emr/carlos/issues/7634) at `24e3e16`, the 1,727 French inputs comprised 519 provisional matches, 753 expected withholdings, 290 missed provisional totals and 165 open readings (8 numeric and 157 withheld). Preserve those denominators. The eight suggestions remain unscored even if the arithmetic works.

On the constructed sheet, R05 and R42 gave 180, while R43 gave `UNREAD_TEXT: cas` with no quantity. All three had `prn=false`, `atMost=false` and no blocker. Look for lost conditions among apparently correct totals too.

1. **Independent review.** The #7628 coordinator gives two bilingual clinicians or pharmacists separate copies of the [sheet](sig-review-sheet.md), away from this proposal, recorded answers and each other's notes. This is a supplemental set. Keep the original #7628 sampling plan. Record independent readings, product assumptions, disputed words, reasoning, risk and issue policy before reconciliation. Have a third reviewer adjudicate disagreements. Keep both opinions, reviewer IDs, dates, rationale and open questions. Only promote approved expectations in a separate reviewed change.
2. **Provenance.** Keep exact directions and source IDs under the [corpus terms](https://github.com/carlos-emr/carlos/blob/75114ad4de695ad7e886d31d71e5d68c020f3fe9/src/test/resources/prescript/sig/README.md). French excerpts are from [PxCorpus](https://doi.org/10.5281/zenodo.6482587), Kocabiyikoglu et al. (2022), [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/). Data provided by the [U.S. Food and Drug Administration](https://open.fda.gov) from FAERS ([CC0](https://open.fda.gov/license/), repeated spaces collapsed). CARLOS analysis and synthetic contrasts are AGPL-3.0-or-later. Keep added context and edited wording separate. Use only permitted de-identified material. Reserve unseen licensed Canadian French and mixed-language families, including their paraphrases, for external evaluation.
3. **Compare again for each change.** Freeze the input, product, anchors, adjudicated references and base SHA. Classify by reviewed language (English, French, mixed, unknown) and risk (e.g. wrong dose, wrong timing, lost condition, wrong site, dispensing only). For each group report paired before/after counts and denominators for correct and incorrect suggestions, justified withholding, missed calculations, bound errors, timing and unit errors, missed and unnecessary blockers. Count a matching number with a wrong unit as an error. Separately report flag and timing errors even when the amount matches. Clinical rates and risk labels are unavailable pending review. Report unscored cases separately.
4. **Inspect changes.** Diff both corpora before rewriting any snapshot. For every numeric gain, loss or change, including changes of unit or bound, attach source ID, both readings, arithmetic, disputed span and reviewer disposition. Inspect changed fields and blockers even at equal totals. Keep the recorded diff separate from independent expectations. Investigate every unexplained change before accepting it.

## Regression and implementation plan

| Surface | Required checks after approval |
| --- | --- |
| [Active prescription card](prescribing-quantity-calculation.md) | In English and French locales enter each contrast, blur, edit and preview. Check dose bounds, unit, frequency, duration, sites, PRN, bound label, quoted span and blocker separately. Test highlighting after tabs, decomposed accents and curly apostrophes. Toggle between full and truncated directions. A stale response must never restore a loading-only or previous total |
| Reselection and overrides | For PX-0524, PX-1010 and PX-1073 switch from no product to matching, conflicting and missing strength, then back. Recalculate generated values only. Repeat with a typed quantity equal to the old suggestion, a different amount, a cleared field and an explicit bottle. Preserve manual corrections, quantity provenance and units. A manual count cannot dismiss B |
| Save, reload, renew and print | Confirm Q permits manual and blank saves, B persists server-side until corrected, and N introduces no prompt. Compare stored directions, preview, reprint and renewed card including conditions, negation and times. Check edited renewals and favourites. Never infer a whole taper from first-step fields or append an old printed footer |
| Retired `WriteScript.jsp` | Run the same compatible inputs through `rx-legacy-sig.js` preview and compare amounts and units. Test receipt recovery with `updateAndPrint`. It cannot commit new edits. Verify the issued record stays unchanged on reload |
| [CDS exchange](release-2026.08-recovery.md) | Inspect the actual exported medication and retained text for divided doses, conditional insulin, R05/R43, site exclusions, package units and partial schedules. Compare dose, frequency, quantity, dispensing unit and patient/pharmacy text independently. A code such as BID loses slots and conditions. Preserve the full directions and leave unsupported structured claims unset. Check retained source where the exchange format is limited |

No behaviour change is approved here. Split work after adjudication, with the comparison above and the relevant editor tests required for each change.

| Owner and open decision | Bounded implementation and review criterion |
| --- | --- |
| Bilingual panel and parser maintainers — succession, conjunction and missing boundaries | Attach spans and relations at step composition. Distinguish PX-1072 from PX-0935. Reject silent overlap in PX-0409 and loading-only answers |
| Prescribing lead and calendar maintainers — anchors, pauses and repeat supply | Resolve course ends and event times. Check PX-0054/0496, partial weeks, all six omissions/stops and separate fills. Preserve the #7602 controls |
| Bilingual panel and prescribing safety lead — condition scope, PRN, bound labels and new blockers | Attach actions to doses. Test R05/R43 and hold versus rescue. Review every changed save decision separately from quantity |
| Pharmacist and calculation maintainers — maximum denominator | Validate calendar, rolling, site and phase limits. Require the 13-capsule control and the cross-midnight failure in both word orders |
| Pharmacist and product maintainers — bare counts, strength, allocation and measurement | Require reselection tests and exact arithmetic, including PX-0542, PX-1395 and PX-1575. No automatic package conversion |
| Card and CDS maintainers with clinical reviewer — division and export representation | Verify both divided phrasings, insulin, raw directions and manual edits end to end. Do not release a new interpretation that a downstream field misrepresents |
