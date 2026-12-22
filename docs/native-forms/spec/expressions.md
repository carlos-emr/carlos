# Expressions

One small typed language is used for conditions, calculations, prefill, display, storage constants and print. A Java and a JavaScript interpreter evaluate it. Both run the same [fixtures](../../../src/test/resources/native-forms/expressions.json). There is no `eval`, no regular expression from a package and no access to anything that is not listed here.

An expression is a literal (`"text"`, `12.5`, `true`, `null`) or an object. The first key is the operator.

**Types:** `text`, `decimal`, `boolean`, `date` (a full calendar date), `list` of one of these, `rows`. **`null` means missing**: not answered, unknown, or not a valid value of its type. Missing is never zero, never `false` and never an empty text. Types are checked at installation; a mismatch refuses the package.

## References

| Form | Value |
|---|---|
| `{"item": "linkId"}` | Current answer. Boolean: yes, no or missing. A choice gives its code as text. An empty text is missing. Inside a repeating group: the answer of the same row |
| `{"items": ["a","b"]}` | List of current answers, missing ones included |
| `{"column": "linkId"}` | List of one question over all rows of its repeating group, in order |
| `{"stored": "linkId"}` | Answer in the revision that was opened, missing for a new record |
| `{"fact": "patient.birthDate"}` | [Chart fact](operations.md#facts) |
| `{"derived": "name"}` | Value of `behaviour.derived` |
| `{"result": "operation"}`, `{"result": "operation", "field": "name"}` | Output of an operation that is loaded with the record |
| `{"parameter": "name"}` | Declared launch parameter |
| `{"var": "name"}` | Command argument or step result. `{"var": "row", "field": "date"}` reads one field |
| `{"record": "…"}` | `isNew`, `isReadOnly`, `created`, `edited`, `author`, `id`, `origin`, `isLatest`, `page` |
| `{"submission": true}` | Name of the submission that is being checked, otherwise missing |

## Operators

Arguments are written as a list, or as a single value for one argument.

| Group | Operators |
|---|---|
| Logic | `and`, `or`, `not`, `if` `[condition, then, else]`. A missing condition counts as false. `and`/`or` accept 1 to 1000 arguments |
| Presence | `answered`, `missing` one value. `anyAnswered`, `allAnswered` a list |
| Comparison | `eq`, `ne`, `lt`, `le`, `gt`, `ge` same type, two arguments. `eq`/`ne` with a missing side: `eq` is false, `ne` is false; use `missing`. Text comparison is exact. `in` `[value, [literals]]` |
| Numbers | `add`, `sub`, `mul`, `div`, `idiv` (floor), `mod` (floor), `neg`, `abs`, `pow`, `min2`/`max2` two numbers. A missing argument gives missing. Division by zero gives missing |
| Lists | `sum`, `mean`, `min`, `max` skip missing entries and give missing when nothing is left. `count` counts entries that are not missing, or `true` entries of a boolean list. `sumOf` is `add` for a list and gives missing when any entry is missing |
| Rounding | `round` `[value, digits]` half up (away from zero), `floor`, `ceil` |
| Selection | `map` `[value, {"code": result}, default?]`, `bands` `[number, [[minimum, result], …], below?]` (ascending, last minimum reached), `first` `[a, b, …]` first that is not missing, `cases` `[[condition, result], …, default?]` |
| Text | `concat` (missing is empty), `join` `[separator, a, b, …]` leaves missing out, `trim`, `upper`, `lower`, `slice` `[text, start, end]`, `padLeft` `[text, length, "0"]`, `length`, `contains` `[text, part]`, `startsWith`, `replace` `[text, find, with]` (literal), `lines` (list), `text` (decimal or boolean to text, plain notation without exponent), `number` (text to decimal: optional sign, digits, optional `.` and digits, surrounding blanks; anything else is missing), `leadingNumber` (the number at the start of a text) |
| Format | `fixed` `[number, digits]` text with exactly that many digits, rounded half up. `format` `[date, pattern]` with patterns built from `yyyy yy MM MMM MMMM dd d` and separators; month names in the form language |
| Dates | `date` `[y, m, d]`, `toDate` `[text, order]` order `year-first`, `day-first`, `month-first`, `year`, `month`, `day`, `addDays`, `addMonths`, `addYears` (last valid day), `days` `[from, to]` can be negative, `age` `[birth, on, "years"\|"months"\|"weeks"\|"days"]` completed units, missing if `on` is before `birth` |
| Times | `minutes` `[time]` minutes after midnight of `HH:MM[:SS]` or `HHMM` text. `elapsed` `[date1, time1, date2, time2]` minutes between two clinic-local moments, using the clinic time zone |
| Rows | `rows` `[group]` as `rows`; `countRows` `[group, condition?]`; `each` `[rows, expression]` list of the expression per row |

**Arithmetic.** Decimal, not binary. `add`, `sub`, `mul` are exact. `div`, `mean` and `idiv` work with 34 significant digits, half even, before any `round`. `pow` with a whole exponent from 0 to 64 is exact. Any other exponent, positive base only, is calculated in binary64 and rounded to 12 significant digits. Results beyond 10^30 or a scale above 40 are missing. A calculated result is stored in plain notation without trailing zeros unless `fixed` made it a text.

**Order.** Calculations, derived values and copies form one graph. It must not contain a cycle and is evaluated in dependency order, then in file order. A command's assignments are applied together before anything is recalculated. One edit triggers one evaluation of what depends on it.

**Dates and today.** `today` is the clinic's calendar day at the server when the editor was opened, and stays the same until it is saved or reopened. `days`, `age` and `addDays` use calendar days without a time zone.

**Limits.** 200 operators deep, 5,000 nodes per expression, 200,000 evaluated nodes per request. Exceeding the last one refuses the request.
