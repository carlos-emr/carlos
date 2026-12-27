# Expressions

One small typed language is used for conditions, calculations, prefill, display, storage constants and print. A Java and a JavaScript interpreter evaluate it. Both run the same fixtures, `src/test/resources/native-forms/expressions.json` in the source of CARLOS, which also show each operator with its result. There is no `eval`, no regular expression from a package and no access to anything that is not listed here.

An expression is a literal (`"text"`, `12.5`, `true`, `null`) or an object with exactly one operator or reference as its key; `result` and `var` can also have a `field`. A number literal has at most 15 digits and 15 decimals.

**Types:** `text`, `decimal`, `boolean`, `date` (a full calendar date), a list of one of these, `rows`. **`null` means missing**: not answered, unknown, or not a valid value of its type. Missing is never zero, never `false` and never an empty text. Types are checked at installation; a mismatch refuses the package.

## References

| Form | Value |
|---|---|
| `{"item": "linkId"}` | Current answer. Boolean: yes, no or missing. A choice gives its code as text. An empty text is missing. Inside a repeating group: the answer of the same row |
| `{"items": ["a","b"]}` | List of current answers of one type, missing ones included |
| `{"column": "linkId"}` | List of one question over all rows of its repeating group, in order |
| `{"written": "linkId"}` | Text of the current answer exactly as it was written or stored, also when it is no value of its type, such as `2020-00-15` for a date. Missing when nothing is there, and for `0000-00-00`, with which a database marks an empty date. Only for a question outside repeating groups |
| `{"stored": "linkId"}` | Answer in the revision that the window continues: the one that was opened, and after a save the one that it has written. Missing for a new record. A question of a repeating group can only be asked for in a rule for a question of the same group, and means the row of that rule: inside `where`, `each` and `countRows` over the group it is refused |
| `{"fact": "patient.birthDate"}` | [Chart fact](operations.md#facts) |
| `{"derived": "name"}` | Value of `behaviour.derived` |
| `{"result": "operation"}`, `{"result": "operation", "field": "name"}` | Output of an operation that is loaded with the record: its rows, or one field of the first row, missing when there is no row |
| `{"parameter": "name"}` | Declared launch parameter |
| `{"var": "name"}` | Command argument or step result. `{"var": "found", "field": "date"}` reads one field |
| `{"var": "row", "field": "date"}` | Inside `where`, `each` and `countRows`: one field of the current row |
| `{"record": "…"}` | `isNew`, `isReadOnly`, `isLatest` (boolean), `created`, `edited` (date), `author`, `id`, `origin` (of the first revision: `carlos`, `oscar19`, `unknown`), `page` (text) |
| `{"record": "savedBefore", "release": "1.2.0"}` | Whether the record began before this release of the package (boolean), see below |
| `{"submission": true}` | Name of the submission that is being checked, otherwise missing |

**What an answer says although it is no value.** An old record can hold a text that its question does not read, and a box can hold a date that is not finished. `item` is missing then, as for an empty box. `written` tells the two apart: `{"and": [{"missing": {"item": "due"}}, {"answered": {"written": "due"}}]}` is true for a box that is answered without a valid date, which gets a message of its own. A result that reads `written` follows every change of the text, also when the value stays missing. The text can be shown and compared. It is never written to a log, and a message that prints it marks it as the stored text.

**A record that began before a release.** A wording that changed must not appear over answers that were given to the old one. `savedBefore` is true when the first revision of a saved record was saved by the earlier program or by an earlier release of the package. The first revision of the whole chain decides, also after later edits and for a record that continues an original one. For a new record it is false, and it stays false when that record is saved for the first time.

Releases are compared number by number: 1.10.0 follows 1.9.12. The release is three numbers and not higher than the package's own; anything else is refused at installation. When the first revision cannot be read the value is unavailable, like a failed read of the chart: what depends on it is shown as unavailable, never as if it were false.

## Operators

Arguments are written as a list, or as a single value for one argument. An operator with a missing argument gives missing, unless the table says otherwise. *Values* are 1 to 1,000 arguments, each a value or a list of the same type, in any mix.

| Group | Operators |
|---|---|
| Logic | `and`, `or` *values*: one `false` decides `and`, one `true` decides `or`; otherwise a missing entry makes the result missing. `not` of missing is true. `if` `[condition, then, else]`: a missing condition counts as false. Only the chosen branch is evaluated |
| Presence | `answered`, `missing` one value. `anyAnswered`, `allAnswered` *values*. They never give missing. A text of blanks, tabs and line breaks is no answer here (see below) |
| Comparison | `eq`, `ne`, `lt`, `le`, `gt`, `ge` two arguments of one type; order for text, decimal and date. Text comparison is exact, by UTF-16 code unit. With a missing side `eq` and `ne` are false, and the four order operators give missing, so that a range check does not fail an unanswered question. `null` cannot be compared; use `missing`. `in` `[value, [literals]]` or `[value, list expression]` is false for a missing value |
| Numbers | `add`, `mul` *values*, `sub`, `div`, `idiv` (floor), `mod` (floor, sign of the divisor), `pow`, `min2`, `max2` two numbers, `neg`, `abs`, `floor`, `ceil`. Division by zero gives missing |
| Lists | `sum`, `mean`, `min`, `max`, `first` *values* skip missing entries and give missing when nothing is left. `min` and `max` also take text and dates. `sumOf` is another name for `add`, which gives missing when any entry is missing. `count` counts entries that are an answer, of booleans only `true`. `at` `[list, position]` starts at 0 and gives missing outside the list |
| Rounding | `round` `[number, digits]` half up, away from zero, 0 to 20 digits |
| Selection | `map` `[value, {"code": result}, default?]` for a text, a boolean or a plain number; a missing value gives missing, an unlisted one the default. `bands` `[number, [[minimum, result], …], below?]` ascending, the last minimum reached. `cases` `[[condition, result], …, default?]` the first condition that is true |
| Text | `concat` *values* and `join` `[separator, values…]` leave missing out. `trim`, `upper`, `lower`, `length`. `slice` `[text, start, end?]` from 0, without the end. `part` has the same arguments and the same result, for a part of a number that is meant (see below). `padLeft` `[text, length, "0"]`. `contains` `[text, part]`, `startsWith`, `consistsOf` `[text, characters]` (only these characters) are false for a missing argument. `replace` `[text, find, with]` literal. `split` `[text, separator]` and `lines` give a list, with missing for an empty part. Lengths and positions count characters, also outside the basic plane |
| Conversion | `text` of any value: plain notation without exponent, `true`, `2026-01-31`. An answer keeps the decimals it was written with. `number`: optional sign, digits, optional `.` and digits, surrounding blanks; anything else is missing. `leadingNumber`: the number at the start of a text |
| Format | `fixed` `[number, digits]` text with exactly that many digits, rounded half up. `format` `[date, pattern, language?]` with patterns built from `yyyy yy MM M MMM MMMM dd d`, blank, `/`, `.`, `,` and `-`. `language` is `en`, `fr`, `es`, `pl` or `pt` and decides the month names (see below) |
| Dates | `date` `[y, m, d]`, `toDate` `[text, order]` order `year-first`, `day-first`, `month-first`, separator `-` or `/`, four-digit year. `year`, `month`, `day`. `addDays`, `addMonths`, `addYears` (last valid day; missing for a number that is not whole). `days` `[from, to]` can be negative. `age` `[birth, on, "years"\|"months"\|"weeks"\|"days"]` completed units, missing if `on` is before `birth`; a birthday that a month lacks falls on the first day of the next one: somebody born on 29 February is a year older on 1 March, as on the original pages. `addMonths` and `addYears` are not an age and keep the last valid day |
| Times | `minutes` `[time]` completed minutes after midnight of `H:MM`, `HH:MM`, `HH:MM:SS` or `HHMM` text. `elapsed` `[date1, time1, date2, time2]` completed minutes between two clinic-local moments in the clinic time zone, negative when the second is the earlier one. When the clocks go back, a time that occurs twice is the first of the two. When they go forward, a time that they skip does not exist, and the result is missing |
| Rows | Rows are the name of a repeating group (`"visits"` or `{"rows": "visits"}`), an operation result, or a variable. `where` `[rows, condition]` gives rows, `countRows` `[rows, condition?]` a number, `each` `[rows, expression]` a list. Missing rows are no rows |

**A missing condition is not met.** In `when` of a node, a page, a step or a dependency, a value that is missing counts as false: nothing is shown or carried out, and the dependency does not apply. A `when` that is absent is true. In `valid` of a check a missing value counts as valid, and in `refuseWhen` of a report as no reason to refuse. So no `if` is needed around a comparison.

**Not complete, or not on that day.** `elapsed` is missing for two reasons that need two sentences. A date and a time are complete when the date is answered and `minutes` of the time is. Such a time does not exist on its day when the minutes from it to noon of the same day are missing, because noon always exists:

```json
{"and": [{"answered": {"item": "startDate"}}, {"answered": {"minutes": {"item": "startTime"}}},
         {"missing": {"elapsed": [{"item": "startDate"}, {"item": "startTime"}, {"item": "startDate"}, "12:00"]}}]}
```

**A text without a word is no answer.** The original pages stored blanks, tabs and a line break for a text box that nobody had filled in. `answered`, `missing`, `anyAnswered`, `allAnswered` and `count` take a text for an answer only when `trim` leaves something of it. So nothing is asked for it, and a condition on it does not hold. A question that has to be answered and an answer on paper follow the same rule (`Values.isAnswer`, `isAnswer` of `expression.js`). The value itself is not changed: `item`, `written`, `eq`, `first`, `concat` and `join` still give the text as it is stored, the record keeps it, and history and export show it. `{"trim": …}` gives missing for it.

**A number of somebody or a code is there completely or not at all.** A part of the number of a person, a practice, a claim or a telephone is the number of somebody else, and a shortened code is another code. [Numbers and codes](operations.md#numbers-and-codes) lists the facts and results that are one. The compiler follows them through every operator, derived value, row and variable, and through every question that takes one, and refuses a `slice` of it: a `slice` shortens. Comparing with a slice is allowed, as in `{"eq": [{"slice": [{"fact": "patient.hin"}, 0, 1]}, "9"]}`, because nobody sees the part. Where a part is meant, such as an area code or the groups of a printed number, the package says so with `part`: `{"part": [{"fact": "patient.phone"}, 0, 3]}`. `part` is not for a text that is too long for its place. A list that `split` makes needs neither of them.

**The language of a month name.** Without `language`, `MMM` and `MMMM` are in the language of the window. That is right for a sentence that is only shown. An answer, a column of the storage and what an operation writes must not depend on the window in which somebody saved, so there the compiler puts in the language of the package, also into the derived values that they read. `language` states another one.

A result that is an empty text is missing. The literal `""` stays a text: use it only for a result that has to be stored as blank.

**Arithmetic.** Decimal, not binary. `add`, `sub`, `mul`, `idiv` and `mod` are exact, and every result is then rounded half even to 34 significant digits and 40 decimals; a result of 10^30 or more is missing. `pow` with a whole exponent from 0 to 64 is exact. Any other exponent needs a positive base and gives 12 significant digits; both interpreters calculate it with the same decimal steps, not with `Math.pow`. A number that was calculated has no zeros at the end of its decimals. One that was only taken over, by `item`, `number`, `min`, `max`, `first` or a branch of `if`, keeps those that it was written with: `{"number": "82.50"}` is 82.50. The two are equal, and `fixed` writes as many decimals as it is told.

Exact arithmetic can differ from binary arithmetic by one unit of the last digit where the exact value lies halfway: a body mass index of exactly 18.75 is 18.8 here, as on the original pages, while the first native version of the forms squared the height and showed 18.7. Compare a converted calculation with the original page's own formula, not with a later copy of it.

**Order.** Calculations, derived values and copies form one graph. It must not contain a cycle and is evaluated in dependency order, then in file order. A command's assignments are applied together before anything is recalculated. One edit triggers one evaluation of what depends on it.

**Dates and today.** `today` is a calendar day of the clinic, from the clock of the server and never from the clock of the device. A sheet can stay open past midnight, so the place of the expression decides which day it is:

| Place | `today` |
|---|---|
| Prefills, live answers, chart refresh, calculations, derived values, conditions, styles and every text on the page | The day on which the sheet was opened, also after a save. Nothing changes under the clinician's hands |
| Every step of a command except `calculate`, also of a command that an event starts, and the calendar | The day at that moment |
| Checks | On the page the day at that moment, at the server the day of the request |
| Effects and the columns that storage sets | The day of the request that saves |
| Every operation that the server runs | The day of the request that runs it. For the operations of the opening that is the day of the opening |
| Paper | The day of printing |

The page adds the time that has passed since the opening to the time of the server (`clinic.now` in the [page data](runtime.md)). The day never goes back to a day before the opening. A condition of a step is part of the command. A calculation keeps the day of the opening also when a command starts it or a check reads it, so that the page and the server calculate the same: a rule that compares an answer with `today` names `today` itself. `now.time` follows the same table. `days`, `age` and `addDays` use calendar days without a time zone.

**Limits.** The size of an expression, of all expressions of a file and of one evaluation are in the [table of limits](README.md#limits). Exceeding the work of one request refuses the request.

## Tests

`scripts/native-forms/expression-vectors.py` writes the shared fixtures. It derives the expected values with Python's `decimal` and `datetime`, and repeats the calculations of the existing forms: body measurements, questionnaire scores, means with a few missing answers, gestation, ages and elapsed times. `scripts/native-forms/expression-differential.js` generates random expressions and compares both interpreters; its header has the commands. After a change to an operator, change its signature and vectors in the Python script, run both scripts, and run `ExpressionFixtureUnitTest` and `scripts/native-form-expression.test.js`.
