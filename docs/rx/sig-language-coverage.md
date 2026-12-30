<!--
  SPDX-FileCopyrightText: 2026 CARLOS Contributors
  SPDX-License-Identifier: AGPL-3.0-or-later
-->

# How much of real prescribing language does the suite cover?

**Recommendation.** Keep the [existing parser stages](../sig-parser.md) and design how a warning, stop or recurrence attaches to a particular step before expanding the vocabulary. A warning at the end of a taper can refer to its last step or to the entire course. The current check treats the warning as applying to the entire course and may request clarification for a valid taper.

## What we can measure

At `08544624`, the 8,657 answer-key rows contain **7,844 distinct direction strings**. Different product contexts can legitimately require different answers for the same text. Only 325 rows (318 distinct strings) come from the five `published-*.tsv` tables and PxCorpus. Of the 92 rows in the five published tables, 75 have an added duration. The 233 French rows come from [an experiment with 55 participants](https://aclanthology.org/2022.lrec-1.109/). The [corpus inventory](../../src/test/resources/prescript/sig/README.md) distinguishes those expected answers from 27,978 FAERS and 1,727 PxCorpus observations. Recorded outputs detect changes. They cannot establish clinical accuracy. In particular, the FAERS filter requires ten distinct cases per text, excluding wording found in fewer than ten cases in the selected quarters. This threshold does not measure rarity in clinical use.

The expanded suite adds 39 exact FAERS directions to the full key, bringing the externally sourced total to
364 of 8,741 rows (357 distinct externally sourced texts). Another 16 FAERS and 48 original UK directions
test only whether the parser withholds a quantity. This keeps missing course lengths and conditional endpoints
visible without treating a guessed frequency as a correct answer. The 34 synthetic schedules and 11 PR review cases
are counted separately. The [French review](https://github.com/carlos-emr/carlos/issues/7628) tracks the 1,495 distinct PxCorpus
texts outside the full key. The 233 rows already in the key cover 232 different texts.
[Issue #7634](https://github.com/carlos-emr/carlos/issues/7634) tracks phase boundaries, temporal scope,
conditional instructions and the distinction between a dose, a product strength and a dispensing unit.

A case-insensitive search of the original answer-key directions found six examples of `NOT DAILY`, all paired with weekly dosing, and zero occurrences of `every other` immediately followed by a weekday name. Test contrasting pairs alongside common examples. A negation that supports a weekly schedule can contradict a daily one. Two different weekdays can have the same frequency.

The following counts use the first TSV column at the same revision, excluding headers. They count rows once per pattern, ignoring case and matching whole words. The patterns overlap.

| Wording or length | Answer key (8,657) | FAERS (27,978) | PxCorpus (1,727) |
| --- | ---: | ---: | ---: |
| At least 100 characters | 94 | 7 | 278 |
| Contains `then` or `puis` | 657 | 129 | 89 |
| Contains at least two occurrences of `then` or `puis` | 60 | 0 | 13 |
| Contains `day` or `jour` followed by whitespace and an integer | 91 | 207 | 16 |
| Contains `loading`, `maintenance` or `taper` | 33 | 130 | 0 |

The longest FAERS text in this sample has 100 characters, compared with 276 in PxCorpus. Use the latter to exercise longer instructions and multiple transitions. A mention of a numbered day can describe a start date, a dose change or a duration. Have a reviewer label that distinction before scoring a parser.

## Examples at the edge of the recorded data

- A [FAERS direction starting on day 15](../../src/test/resources/prescript/sig/recorded/faers.tsv#L23969) specifies a two-week interval without an endpoint. The start day cannot supply a duration.
- A [truncated FAERS loading schedule](../../src/test/resources/prescript/sig/recorded/faers.tsv#L24108) changes interval and breaks off at maintenance. A count for the loading phase alone would misrepresent the entire prescription.
- A [French PxCorpus dose escalation](../../src/test/resources/prescript/sig/recorded/pxcorpus.tsv#L935) moves from alternate mornings to daily dosing and then increases the dose across multiple two-week phases. An eight-week duration alone does not determine the tablet count.

These examples are useful for designing synthetic pairs. They do not estimate how often a pattern occurs in a clinic.

## What to test next

| Evidence from published prescriptions | Synthetic test family |
| --- | --- |
| [Yang et al.](https://pmc.ncbi.nlm.nih.gov/articles/PMC10398147/) identified 3,797 concepts across 25,000 US ambulatory e-prescriptions. Nearly 85% of concepts occurred at most three times, covering 16% of prescriptions. Rare examples included a taper by numbered days and eye drops changing from quarter-hourly to hourly within one day, then four times daily. | Compare an explicit step duration with equivalent numbered days. Withhold a total when the final phase is open or the boundaries of a partial day are unresolved. |
| [Karystianis et al.](https://pmc.ncbi.nlm.nih.gov/articles/PMC4748480/) found variability in about a quarter of over 56,000 common UK primary care directions. | Combine dose ranges, interval ranges, conditional use and a written maximum. Verify the limiting bound and its units. |
| [Lester et al.](https://pmc.ncbi.nlm.nih.gov/articles/PMC9552209/) documented structured transcription errors involving collapsed mixed fractions, mass recorded as tablets and mismatched daily frequencies. | Compare a spaced mixed fraction with an ambiguous run of digits. Check units and frequency through preview, save and export. |

## Design scope

The [interpretation proposal](sig-interpretation.md) works through these decisions and links a separate [review sheet](sig-review-sheet.md) without parser answers.

Preserve the affected dose, polarity, weekday set, recurrence interval and phase before reducing a schedule to a display code. Keep both ends of a range until warnings have been checked. Today a range plus a frequency prohibition can require clarification even when the two are consistent. Distinguish an unconditional stop from a conditional hold, monitoring advice and pharmacy instructions. If two plausible readings lead to different totals, withhold the suggestion and identify the disputed words.

Prioritize paired English and French tests for negation, named weekdays and phase boundaries, including mixed-language notes. For a further language, first collect licensed examples and obtain native-speaking clinician or pharmacist review of ambiguous abbreviations, numbers and temporal expressions. Preserve source wording and track synthetic variants separately. Evaluate on withheld wording families, reporting incorrect numeric suggestions, correct suggestions, abstentions and missed save blockers separately by language and clinical risk. Keep individual patient records out of fixtures.
