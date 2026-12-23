# Prescription directions: what changed against release 2026.08

**Clinical review pending.** The following comparisons cover three fixes on [PR #7327](https://github.com/carlos-emr/carlos/pull/7327).
They use synthetic products and directions. The wider parser rewrite still needs its complete release comparison.

The release column uses `RxUtil` and the prescription model at `43a1cdf8fb`. The previous PR column uses
`6f70cbc898`. A dash means there is no suggested quantity. An eye clarification blocks issue until the directions
are clear. Other reasons allow manual review and entry.

## Weekday schedules

Each row starts with `1 drop OU BID` on an ophthalmic solution. Each treatment day uses four drops.
The saved dose is one drop per eye. The directions retain the weekdays and the written start, even though
the saved frequency only records the number of treatment days.

| Rest of the directions | Release | Previous PR | Revised | Reason |
| --- | ---: | ---: | ---: | --- |
| on Mondays and Tuesdays for 10 days starting Monday | — | 12 | 16 | Days 1, 2, 8 and 9 |
| on Mondays and Fridays for 11 days starting Monday | — | 16 | 12 | Days 1, 5 and 8 |
| on weekdays for 10 days starting Monday | — | 32 | 32 | Eight weekdays |
| on weekdays for 10 days starting Friday | — | 32 | 24 | Six weekdays |
| on Mondays and Tuesdays for 10 days | — | 12 | — | Clarify the start |
| on Mondays and Tuesdays for 14 days | — | 16 | 16 | Two complete weeks |
| 5 days per week for 10 days | — | 32 | — | Clarify which days and when to start |
| 2 days on 5 days off for 10 days | 8 | 16 | 16 | The cycle specifies days 1, 2, 8 and 9 |
| every other day for 9 days | — | 20 | 20 | The interval specifies five treatment days |

The revised weekly codes are `BID 2 days weekly` and `BID 5 days weekly`. Partial weeks cannot be reconstructed
from those codes. The inverse calculation only offers complete weeks from an unchanged, unambiguous schedule.
The full-page editor leaves the written days in place. A typed amount or dispensing unit cannot resolve a missing
eye schedule. Review the decision to withhold unnamed partial weeks with [#7223](https://github.com/carlos-emr/carlos/issues/7223).

## Activity and mass

| Tablet strength | Directions | Release | Previous PR | Revised |
| --- | --- | ---: | ---: | ---: |
| 25 mcg | Take 1000 IU daily x 30 days | 30 | 30 | — |
| 0.025 mg | Take 1000 IU daily x 30 days | 30 | — | — |
| 25 mcg | Take 1000 IU (2 tabs) daily x 7 days | 14 | 14 | — |
| 1000 IU | Take 1000 IU daily x 30 days | 30 | 30 | 30 |
| 25 mcg | Take 25 mcg daily x 30 days | 30 | 30 | 30 |

The first three cases clear the calculated tablet dose and disable reverse conversion. The daily frequency,
duration and original words remain. A typed product name does not verify an ingredient-specific conversion.
The historical one-unit default for a fresh fixed dose with no known strength remains a separate clinical
decision under [#3876](https://github.com/carlos-emr/carlos/issues/3876) and [#7335](https://github.com/carlos-emr/carlos/issues/7335).

## Product edits

For `Take 1000 mg BID x 7 days`, the release parser returned 14 for each fresh custom name below. The previous
PR correctly calculated 28 for a new 500 mg card but could retain that result after a rename.

| Edit from Metformin 500 mg | Revised dose | Revised quantity | Expected action |
| --- | ---: | ---: | --- |
| Metformin 1000 mg | 1 | 14 | Update the card, saved row and print text together |
| Metformin 750 mg | — | — | Review the strength and enter the intended quantity |
| Metformin | — | — | Require strength for an inferred count after it was removed |
| Metformin 1000 mg with a manually entered 28 | 1 | 28 | Preserve the entered amount and ask for review |

Changing the product alone preserves recorded quantities, dispensing units and manual dose edits for review.
Reject a stale submission before writing any card. The legacy editor requires reconciliation of stale generated
values. These changes use staged state and leave the database schema unchanged.

[How CARLOS reads prescription directions](../sig-parser.md) describes the rules as they are now.
