# Chart facts and clinical operations

A package names facts, operations and link targets from this page and binds them to its questions. CARLOS defines them, their privileges and what they may change. Nothing here belongs to one form: a new entry needs two unrelated uses. A unit test compares the names, types and privileges on this page with the program.

## Rules for every call

- **Patient and user** come from the open form. No input can name another chart, table, column of the chart or address.
- **Privileges.** Each entry names what the user must have for this patient: `r` to read, `w` to write. *Right of the open form* is `_form`, or the `right` that `registration.json` of the calling form names. Only entries that serve the open form itself ask for it. All others keep their own right, whichever form calls them.
- **Kinds.** A `read` reads the open chart. A `lookup` reads directories and never patient data. A `write` runs as an entry of `behaviour.effects`, inside the transaction that saves the revision, or from a command after the clinician has confirmed it, in a transaction of its own; both with the receipt of the request. A request of the page can only carry the inputs that a command of the package names, and those that read unsaved answers, also through a derived value. A repeated request returns the first result and writes nothing. A timed draft save never writes.
- **Result.** `ok` with rows, `denied` when a privilege is missing, or `failed` with the reason. A failed or refused read is never an empty list. A write that fails stops the save.
- **An unanswered input is not an absent one.** When a package binds an input to a question that has no answer, the operation stops, and a write tells the clinician which answer is missing. It never reads the unfiltered chart and never fills in today's date or a status. A package that wants a default writes it down as a literal.
- **Sentences.** An operation does not know the language of its reader. It gives the key of a sentence with the arguments for its places, and CARLOS has the words in all its languages (`form.engine.operation.<key>`). A log has only the key, never an argument. A sentence about the entry itself begins with the `label` that the effect has in the package: "The FAKE loan was closed in the meantime. Reload the form." So a label is written as the beginning of a sentence and without a full stop. An effect without a label, a query and a command say "This entry in the chart". The words that an operation gives in a row, such as `remark` and `reason`, are in the language of the form as well. A code, such as `status`, `issue` or the stored text of a status that CARLOS does not know, is the same in each language.
- **Unknown stays unknown.** A stored code that the program does not know is never shown as the usual case. A word is then `unknown`, with the stored text beside it when there is one; a yes or no is missing.
- **Missing stays missing.** A field without a value is not in the row. Codes, phrases and paddings that only one form needs are expressions of its package.

Inputs are written as follows. The type is after the colon; `texts` is a list of texts.

| Notation | Meaning |
|---|---|
| `name: text` | Required |
| `name?: text` | Can be left out of the package. When it is bound, it must have a value |
| `name~: text` | Can be left out or be empty: a detail that is stored or shown as it is |
| `name!: text` | Must be written in the package, but can be empty, because empty says something too |
| `=name: text`, `=name?: text` | A constant in the package, never an answer |

`limit` is a whole number. When there is more than the limit, the rows say `more`.

## Facts

Facts are read once when the form opens, and only those that the package uses. Text is trimmed; blank text is a missing value.

| Fact | Type | Source |
|---|---|---|
| `today` | date | Calendar day of the clinic |
| `now.time` | text | `HH:MM` |
| `patient.lastName`, `patient.firstName`, `patient.middleNames`, `patient.preferredName`, `patient.aliases`, `patient.pronoun`, `patient.title` | text | Chart |
| `patient.fullName` | text | `Last, First` |
| `patient.formattedName` | text | Name as the chart header shows it |
| `patient.birthDate` | date | Only a complete calendar date from year 1000 on |
| `patient.birthYear`, `patient.birthMonth`, `patient.birthDay` | text | Also of an incomplete date; month and day with two digits |
| `patient.ageText` | text | Age today in the words of the chart. Missing when the birth date is incomplete or in the future |
| `patient.sex`, `patient.gender` | text | Stored code |
| `patient.hin`, `patient.hinVersion`, `patient.hinType` | text | Health card |
| `patient.hinProvince` | text | `patient.hinType` when it is a province or territory |
| `patient.chartNo`, `patient.rosterStatus`, `patient.patientStatus`, `patient.language`, `patient.spokenLanguage` | text | Chart |
| `patient.address`, `patient.city`, `patient.province`, `patient.postal`, `patient.email` | text | Chart |
| `patient.phone`, `patient.phoneExtension`, `patient.phoneWork`, `patient.phoneWorkExtension`, `patient.phoneCell` | text | Chart and its extensions `hPhoneExt`, `wPhoneExt`, `demo_cell` |
| `patient.extension.<key>` | text | Any demographic extension |
| `patient.familyDoctor.name`, `patient.familyDoctor.lastName`, `patient.familyDoctor.firstName`, `patient.familyDoctor.number` | text | Referring doctor of the chart |
| `patient.familyPhysician.name`, `patient.familyPhysician.lastName`, `patient.familyPhysician.firstName`, `patient.familyPhysician.number` | text | Family physician with whom the patient is enrolled: another field of the chart, often another person |
| `provider.lastName`, `provider.firstName`, `provider.formattedName`, `provider.title`, `provider.signature` | text | Signed-in user. `formattedName` is `Last, First` |
| `provider.number`, `provider.ohipNumber`, `provider.practitionerNumber`, `provider.billingNumber` | text | |
| `provider.specialty`, `provider.specialtyCode` | text | Words, and the code of the provider's billing settings |
| `provider.phone`, `provider.fax` | text | Number chosen for prescriptions, otherwise that of the provider record |
| `mrp.lastName`, `mrp.firstName`, `mrp.formattedName`, `mrp.title`, `mrp.signature`, `mrp.number`, `mrp.ohipNumber`, `mrp.practitionerNumber`, `mrp.billingNumber`, `mrp.specialty`, `mrp.specialtyCode`, `mrp.phone`, `mrp.fax` | text | The same of the most responsible provider of the chart |
| `clinic.name`, `clinic.address`, `clinic.city`, `clinic.province`, `clinic.postal`, `clinic.phone`, `clinic.fax`, `clinic.code` | text | Clinic settings |
| `clinic.phones`, `clinic.faxes` | texts | Lists of the clinic settings |
| `appointment.number`, `appointment.reason`, `appointment.location` | text | Visit from which the form was opened, if it is one of this patient and the user may read appointments |
| `appointment.date` | date | The same visit |
| `site.province` | text | Billing region |
| `site.setting.<key>` | text | `carlos.properties`, otherwise the property table |
| `site.settingList.<key>` | texts | The same, separated by commas, semicolons or lines |
| `user.setting.<key>` | text | Preference of the signed-in user |

The manifest lists every setting that the package reads in `requires.settings`, with the full name of the fact. The site approves the list together with the package (`settings` in `policy.json`). A key that looks like a password, token, login or other credential is refused although it is approved.

## Numbers and codes

These facts and results are the number of a person, a practice, a claim or a telephone, or a code of a list. They stand completely where they are shown and stored, or not at all: a part of a number is the number of somebody else, and a shortened code is another code, as the diagnosis 250 is not 2501. The compiler follows them and refuses to shorten them, as [expressions](expressions.md) describes. A family of names such as `patient.extension.<key>` belongs to them, because the program cannot know what a site keeps there; a text that is none is shortened with `part`. Everything else is a word or the identifier of a record.

| Fact or operation | Names |
|---|---|
| Facts of the patient | `patient.hin`, `patient.hinVersion`, `patient.chartNo`, `patient.email`, `patient.phone`, `patient.phoneExtension`, `patient.phoneWork`, `patient.phoneWorkExtension`, `patient.phoneCell`, `patient.familyDoctor.number`, `patient.familyPhysician.number`, `patient.extension.<key>` |
| Facts of the signed-in user | `provider.number`, `provider.ohipNumber`, `provider.practitionerNumber`, `provider.billingNumber`, `provider.specialtyCode`, `provider.phone`, `provider.fax`, `user.setting.<key>` |
| Facts of the most responsible provider | `mrp.number`, `mrp.ohipNumber`, `mrp.practitionerNumber`, `mrp.billingNumber`, `mrp.specialtyCode`, `mrp.phone`, `mrp.fax` |
| Facts of the clinic and the visit | `clinic.phone`, `clinic.fax`, `clinic.phones`, `clinic.faxes`, `clinic.code`, `appointment.number`, `site.setting.<key>`, `site.settingList.<key>` |
| `measurement.latest@1` | `type` |
| `measurement.history@1` | `type` |
| `measurement.type@1` | `type` |
| `lab.results@1` | `code` |
| `medication.list@1` | `atc`, `durationUnit` |
| `allergy.list@1` | `typeCode`, `severityCode` |
| `issue.list@1` | `code` |
| `note.byIssue@1` | `issue` |
| `code.search@1` | `code` |
| `prevention.list@1` | `type`, `providerNumber`, `extension.*` |
| `form.earlier@1` | `answer.*` |
| `form.recorded@1` | `value.*` |
| `episode.current@1` | `providerNumber` |
| `episode.list@1` | `providerNumber` |
| `careTeam.member@1` | `phone`, `fax` |
| `directory.orderingPractitioner@1` | `billingNumber`, `siteNumber` |
| `billing.services@1` | `code` |
| `billing.claims@1` | `number`, `diagnosis`, `bodyPart`, `side`, `natureOfInjury`, `employerArea`, `employerPhone` |
| `billing.employers@1` | `area`, `phone` |
| `directory.provider@1` | `number`, `ohipNumber`, `rmaNumber`, `billingNumber`, `hsoNumber`, `practitionerNumber`, `phone`, `fax` |
| `directory.specialist@1` | `number`, `phone`, `fax` |
| `directory.letterhead@1` | `code`, `phone`, `fax` |
| `preset.answers@1` | `value`, `values` |

## Read operations

### `measurement.latest@1` (read, `_measurement` r)

In: `types: texts`, `instructions: texts`, `onOrBefore?: date`, `=units?: texts`, `=by?: text`, `=wordings?: rows`.
Rows: text `type` `value` `otherUnit` `reading` `unit` `instruction` `status` `remark` `comments` `id` `time`; date `date` `entered`.

The latest reading of each type, in the order of `types`. `by` is `observed` (default) or `entered`.

`date` and `time` say when it was measured, `entered` on which day it was entered. `time` is `HH:MM:SS`, and `00:00:00` when only the day is known: `measurement.append@1` files a reading so. Both are missing when the chart does not record them. A zero date counts as none.

Small and capital letters, accents and blanks at the end make no other type, as in the tables of measurements: `"WT"` also reads what an earlier program filed as `Wt`. `type` is always written as in the package.

**The unit of a value is in its measuring instruction**, for example `in kg`. Only results of a laboratory have a `unit` as well. A clinic can measure weight `in lbs`, and older readings can have another instruction than new ones, so `instructions` has one entry for each type:

| Entry | Readings |
|---|---|
| `"in kg"` | Only those with this instruction. Capital letters, blanks and a full stop at the end make no difference, so `In  KG.` is the same |
| `""` | Only those that have none |
| `"any"` | All. The package says in `units` in which unit its question is, and a reading in another unit is given without a `value` |
| `"unitless"` | All, for values that have no unit, for example a blood group or yes and no |

A type can be named several times, with a different instruction each time. A value is never converted.

**The number of a reading in another unit cannot be taken over.** With `any`, `units` has one entry for each type: the unit of the question, such as `kg`, or an empty text when it has none or the instruction of the type is not `any`. A weight of `154` that was filed `in lbs` then has these fields for a question in kg:

| Field | Here | Content |
|---|---|---|
| `value` | missing | The number, when the reading names no unit or the one of the question |
| `otherUnit` | `lbs` | The unit that the reading names, only when it is another one |
| `reading` | `154 in lbs` | Value and unit as they were filed, for a list or a text beside the question. Always present |

So a list, a button, a suggestion, a calculation or a point of a plot cannot use the number, and the clinician types the value. A reading whose instruction names no unit, such as `without shoes`, is given as before. `measurement.latest@1` also says it itself: `WT: The reading in the chart is in lbs. This form uses kg, so the reading is not offered here.` The compiler asks for the other field: a package that reads `value` also has to read `otherUnit`, or `reading` for a type with an empty unit. The same is true of each command by itself, because a step that assigns a missing `value` empties the answer:

```json
[{"do": "choose", "from": {"result": "weights"}, "as": "chosen",
  "label": {"join": [": ", {"first": [{"text": {"var": "row", "field": "date"}}, "date not recorded"]}, {"var": "row", "field": "reading"}, {"var": "row", "field": "remark"}]}},
 {"do": "alert", "when": {"answered": {"var": "chosen", "field": "otherUnit"}}, "stop": true,
  "message": {"value": {"concat": ["This reading is in ", {"var": "chosen", "field": "otherUnit"}, ". This box is in kg."]}}},
 {"do": "alert", "when": {"missing": {"var": "chosen", "field": "value"}}, "stop": true, "message": {"value": {"var": "chosen", "field": "remark"}}},
 {"do": "assign", "assign": [{"item": "weight", "value": {"number": {"var": "chosen", "field": "value"}}}]}]
```

CARLOS knows the units of weight (`kg`, `g`, `mg`, `µg`, pounds, ounces, stone), of length (`mm`, `cm`, `m`, inches, feet), of temperature (`°C`, `°F`) and the usual ones of laboratories (such as `mmol/L`, `mg/dL`, `%`), each with its common spellings. It compares only units of the same quantity: the `cm` in `at 2 cm above navel` is no other unit for a weight. An instruction that names two of them, such as `kg or lbs`, does not settle the unit, so its number is not given either.

**The unit of the laboratory counts.** When CARLOS files a result, it writes the instruction of the clinic beside it, whatever unit the laboratory sent. So the unit of the laboratory is compared as well, also where a package names the exact instruction:

| Unit of the laboratory, for a form that reads the type `in mmol/L` | What the operation gives |
|---|---|
| `mmol/L`, or none | The value |
| `mg/dL`, or any other that CARLOS knows | No `value`. `otherUnit` is `mg/dL`, and the `remark` says it: `This result is not offered, because the laboratory gave it in mg/dL and this form takes it in mmol/L.` |
| One that CARLOS does not know | The value, and a `remark`: `The laboratory gave this result in "mmol". CARLOS cannot compare that with the unit of this form. Check the unit before you use the result.` |

The last remark also stands beside a result whose instruction names no unit that CARLOS knows, such as `Range:0.04-0.20`, unless the instruction has the words of the laboratory in it. Nothing is said when the instruction is empty: then the package shows `reading`. `reading` always has the unit of the laboratory where there is one.

**A clinic can have its own words for the same unit.** `wordings` lists those that the form accepts: `[{"type": "WT", "instruction": "kg"}]` takes a weight whose instruction is `kg` for one `in kg`. List only what means the same unit: nothing else is guessed, and `in lbs` never belongs there. An empty `instruction` accepts readings that name none, for a value that can only have one unit, such as a heart rate.

**A reading in another unit is not left out silently.** When the chart has a type only with other instructions, the form opens and the clinician reads both: `The chart has WT only like this: "in lbs". This form reads it like this: "in kg". It is not shown.` When the operation reads several types, the others are given and this stands beside them. When it reads only this type, the result is `failed` with that text, so that nothing is calculated as if there were no reading.

**The last word of the laboratory counts.** CARLOS files the results of a laboratory with the status that the laboratory gave them. A reading of the clinic has no `status`, and neither has a result of a laboratory that sends none.

| `status` | Codes of the laboratory | What the operation gives |
|---|---|---|
| `final` | `F` `U` | The value |
| `corrected` | `C` | The value, and a `remark`: `This is a corrected result.` |
| `unfinished` | `P` `I` `R` `S` `O` | The value, and a `remark`: `This laboratory result is not final ("preliminary").` |
| `withdrawn` | `D` deleted, `W` wrong, `X` not obtainable | No `value`. The `remark` says it: `This result is not offered, because the laboratory marked it as "wrong".` |
| `unknown` | Any other | The value, and the code as it is stored: `The laboratory gave this result the status "A".` |

When CARLOS recognises a second report as a version of the first, the chart only has the last version. When it does not, both results stay in the chart, and the first one still says `final`. So results of one type and one time are compared, with their units, as soon as one of them is corrected, withdrawn or not finished:

| Reports, in the order in which the laboratory sent them | Result that has a `value` | `remark` of the other |
|---|---|---|
| final `4.1`, then corrected `3.1` | `3.1` | `This result is not offered, because the laboratory has corrected it to "3.1".` |
| final `4.1`, then wrong | none | `This result is not offered, because the laboratory later marked it as "wrong".` |
| final `4.1`, then wrong, then final `2.9` | `2.9` | `This result is not offered, because a later report has "2.9" for the same time.` |
| final `4.1`, then wrong, then final `2.9`, then wrong | none | `This result is not offered, because the laboratory later marked it as "wrong".` |
| corrected `3.1`, then final `2.9` | none | `This result is not offered, because a report has "3.1" for the same time, marked as "corrected", and it is not clear which one counts.` |
| corrected `3.1`, corrected `2.9`, corrected `3.1` | none | The same, with the other value |
| the order is not known | none | The same |
| `4.1`, final or without a status, then wrong, then preliminary `2.5` | `2.5` | `This result is not offered, because the laboratory later marked it as "wrong".` |
| preliminary `2.9` and final `4.1`, in any order | `4.1` | `This result is not offered, because a report has the final result "4.1" for the same time.` |

The order is the date and time in the messages of the laboratory, never the order in which they arrived. It is not known when a message has no such time, or two have the same.

The last report that says something new counts, with all its results. Another number replaces an earlier one only when it is marked as corrected, or when the earlier one was taken back before. A final result that comes again is a late copy and never replaces a correction. A corrected one that comes again after another corrected one can be a late copy or the next correction, so nobody can tell. Taking a result back counts each time it is said. Within one report, a corrected result counts instead of a final one, and nothing else is compared: a laboratory that calls one of its results not obtainable stands by the other, also when it sends both again. A reading of the clinic itself is never held back.

A clinic can file several tests of a laboratory under one type, such as a fasting and a random glucose. CARLOS knows them by the code of the laboratory. Two of them in one report are two results, and neither corrects the other. When a corrected result has another code than an earlier one, and no report has both, it is not clear which one counts.

`measurement.history@1` and `lab.results@1` give both results. `measurement.latest@1` has room for one, and nobody can tell which one the form means. So it offers neither and names both: `a report has "9.4 mmol/L" for the same time, and it is not clear which one counts`. It does the same when results of one type and one time have different units. A final one is offered beside a preliminary one of another code, which is then named.

The same is true of two numbers for one test, one unit and one time in two reports, when none of them is marked as corrected: the later one can be a correction that the laboratory did not mark, or a second measurement. `measurement.history@1` and `lab.results@1` give both, with `onePerDay` as `several`, and `measurement.latest@1` offers neither and names both. So from a laboratory that never marks its corrections, the clinician always chooses. The same number in the same unit leaves nothing to choose and is offered.

**A result without a time.** Some reports do not say when the test was done, or not in a way that CARLOS can read. The chart then has the moment at which the report arrived. That is not the time of the test, so the row has no `date`, no `time` and no `value`, and its `remark` says: `This result is not offered, because the report that arrived on 2026-02-03 has no readable date for it.`

Whether a result of another time is the same one is for the clinician to decide. `measurement.latest@1` gives the latest result that nothing speaks against, and names the others of that day and of later days: `Also in the chart, but not offered: 4.1 from 2026-02-03 (the laboratory later marked it as "wrong").` It also names one without a time whose report arrived on that day or later, also when `onOrBefore` is an earlier day, and does not name a preliminary result of the same test that has become final.

When nothing can be offered, the row has no `value`, and its `remark` says why. It is the latest reading that is not itself withdrawn. Of several results of one time it is a finished one, because a preliminary one knows only that a finished one exists, and not that nobody can tell whether it counts. Two results without a time are not of one time, so of these it is the one that was entered last. The row then names the others by the same rule as beside an offered result: `This result is not offered, because the laboratory later marked it as "wrong". Also in the chart, but not offered: 6.9 (the report that arrived on 2026-02-10 has no readable date for it).` A result that the first sentence has already quoted is not named again.

With `onOrBefore`, a reading of the clinic without a date is left out, because nobody knows whether it was taken by that day. The clinician reads how many there are: `2 readings without a date are not listed.`

`remark` has everything that the clinician has to know beside a reading, in whole sentences. The page also shows it as a notice, with the type, the value and the day. The number of a withdrawn result is not in the notice, because it can be the one of another patient.

**What a form cannot know.** CARLOS does not file a result without a value, so a wrong one that has none never reaches the chart. The same is true of every result that a laboratory of the type MDS marks as deleted, wrong or not obtainable. When CARLOS sees that the two reports belong together, it takes the earlier values out of the chart; otherwise the earlier value stays there and still says `final`. Reports of the types BioTest and TrueNorth have the time of the last change of status in the place of the time of the test, so a correction or withdrawal has another time than the result that it is about, and the two are not compared. In these cases only the reports themselves tell. A result that the laboratory has marked as not to be disclosed without the consent of the patient has no mark here, and neither has the page of the measurements in the chart, which shows it to everybody with the same right. `lab.results@1` gives no value for it.

### `measurement.history@1` (read, `_measurement` r)

In: `types: texts`, `instructions: texts`, `since?: date`, `until?: date`, `=units?: texts`, `=limit?: decimal`, `=order?: text`, `=wordings?: rows`.
Rows: text `type` `value` `otherUnit` `reading` `unit` `instruction` `status` `remark` `comments` `id` `time`; date `date` `entered`; boolean `more`.

The readings of these types. `types`, `instructions`, `units` and `wordings` are the same as for `measurement.latest@1`, also the fields of a row and what is said about readings that are not shown. `order` is `newest` (default) or `oldest`. `limit` is 1 to 1000, by default 200, and always keeps the newest.

**Readings without a date** stand at the end in either order, without `date` and `time`. A list says so in their place, as the example above does. A curve cannot use them, because the age at the reading is not known: `entered` is only the day on which somebody typed it. With `since` or `until` they are left out, and the clinician reads how many: `2 readings without a date are not listed.`

**Results that a laboratory has corrected or taken back** are in the list without a `value`. A package that reads `reading` also has to read `remark`, so that the line of a list says it.

**Readings that belong together**, such as the height and the weight of one visit, have the same `date` and the same `time`. The same day alone is not enough: a child can be weighed twice on it.

**The age at a reading** is a calculation of the package, for example `{"age": [{"fact": "patient.birthDate"}, {"var": "row", "field": "date"}, "months"]}` in the label of a list. It is missing when the birth date of the chart is not complete.

### `lab.results@1` (read, `_lab` r)

In: `=codes: texts`, `since?: date`, `until?: date`, `=origin?: text`, `=numeric?: boolean`, `=onePerDay?: boolean`, `=limit?: decimal`.
Rows: text `id` `code` `value` `unit` `range` `abnormal` `status` `statusText` `labId` `origin` `issue` `reason` `reported`; date `date`; boolean `more`.

Finished results of the named tests, oldest first. `status` is `final`, `corrected`, `unknown` or `withdrawn`. Results that are pending, preliminary, not verified or partial are left out. Several laboratories file no status beside a measurement: its value is then given with `unknown`. In a report, a missing status has to be looked up: the result has the `issue` `status`, without `statusText`. `origin` restricts to `reports` or `measurements`. `limit` is 1 to 1000, by default 200. A result that somebody has to look up in the report has an `issue` and no value: `unverified` (the report is also in another chart), `blocked`, `status` (its status is not known, `statusText` has the stored text), `date` (the report has no readable time for the test, or one that cannot be right), `value` (not a number although `numeric` is asked for) or `several` (one day has results of different times, or with different values or units, see `onePerDay`).

A laboratory can correct a result or take it back in another report. Then the last word of the laboratory counts, by the same rules as for `measurement.latest@1`, among the results of one code and one time. For the same results, all three operations give the same reasons. The others have no value, but an `issue`:

| `issue` | Meaning | `reason`, a part of a sentence |
|---|---|---|
| `replaced` | A corrected or a new result counts instead. It has a row of its own | `the laboratory has corrected it to "3.1"` |
| `withdrawn` | The laboratory took it back, and there is no other | `the laboratory later marked it as "wrong"`, or `the laboratory marked it as "wrong"` in the row of the report that says so |
| `unclear` | Nobody can tell which one counts. Every one of them has this issue | `a report has "3.1" for the same time, marked as "corrected", and it is not clear which one counts` |

The report that takes a result back has a row of its own only when no other row of this test and time says it: when it is the only report, or when an earlier result is `unverified` or `blocked`. Such a result keeps its `issue` whatever another report says, because somebody has to look at its report anyway. For a result without a status, the other report has said more, so it has the `issue` that this report gives it.

These rows have the number as it was `reported`, only to be shown: `The INR of 2026-02-03 (2.4) is not on the sheet, because the laboratory has corrected it to "3.1".` Only a result that is itself marked as deleted, wrong or not obtainable has none, because its number can be the one of another patient. A package that reads `reported` also has to read `reason`.

With `onePerDay`, there is one row for a code, in capital or small letters, and a day, and one for each result that is `unverified` or `blocked`, or whose date is missing or cannot be right. A replaced result gives way to the one that replaced it, and a withdrawn one to any other result of the day. When the rest have different times, the row is `several`, also when one of them has an `issue` of its own: a doubtful result of the morning does not hide one of the afternoon. When they are all of one time and one of them has an `issue`, the row has that `issue`, and nothing in it names the other results of this time. When none has an `issue`, different values or units are `several`. A result without a unit does not differ from one that has a unit.

A row beside a withdrawn result of the day names it in its `reason`: `another result of that day does not count, because the laboratory marked it as "not obtainable"`. When the row has a `value`, the page shows this as a notice.

### `medication.list@1` (read, `_rx` r, `_demographic` r)

In: `=scope: text`, `=order?: text`, `=inEffect?: boolean`, `=capitals?: boolean`, `=review?: boolean`.
Rows: text `id` `name` `summary` `instructions` `dose` `schedule` `frequency` `route` `startText` `atc` `provider` `duration` `durationUnit` `quantity` `repeats` `product` `directions` `reason` `minimumOnly` `maximumOnly` `writtenQuantity` `chartQuantity` `writtenRepeats` `chartRepeats` `version` `listVersion`; date `startDate` `endDate`; boolean `longTerm` `prn` `noSubs` `imported` `inEffect` `unitUnconfirmed`.

`scope` is `current`, `longTerm` or `all`. `order` is `position` (default), `positionDescending` or `newest`. `inEffect` is false for a stopped medication, and missing when an imported one says that it is not known. `duration`, `durationUnit` (`D`, `W` or `M`), `quantity` and `repeats` are as they are stored, and missing when nothing is. `noSubs` says that the pharmacy may not substitute, and is missing when an import did not say. `imported` medications come from a transfer; their fields can be incomplete, so a form shows `instructions` for them. With `review`, each row has the texts and versions that `medication.review@1` asks for.

### `allergy.list@1` (read, `_allergy` r)

In: `=capitals?: boolean`.
Rows: text `id` `description` `type` `typeCode` `reaction` `severity` `severityCode` `startText` `summary` `listVersion`; date `startDate` `entered`.

Active allergies. Archived ones are never given. No rows means that none are recorded, not that the patient has none. `severity` is `Unknown` and `type` is missing when the stored code, in `severityCode` or `typeCode`, has no name.

### `issue.list@1` (read, `_eChart` r, `_casemgmt.issues` r)

In: `codes?: texts`, `=resolved?: boolean`.
Rows: text `code` `system` `description`; date `date`; boolean `resolved` `acute` `certain` `major` `withheld`.

Issues of the chart, unresolved ones first. When the user may not read some of them, every row says `withheld` and the result has a message, without saying which. When no other row is left, the result is `denied`.

### `note.byIssue@1` (read, `_eChart` r, `_casemgmt.notes` r)

In: `=issues: texts`.
Rows: text `issue` `text` `provider`; date `date`; boolean `withheld`.

Current notes under the named issues, in the order of the chart. Locked notes are withheld like those that the user may not read.

### `prevention.list@1` (read, `_prevention` r)

In: `types?: texts`, `=category?: text`, `=status?: text`, `=order?: text`, `=withExtension?: text`, `extensionValue?: text`.
Rows: text `id` `type` `name` `category` `dateText` `status` `statusText` `provider` `providerNumber` `extension.*`; date `date` `nextDate`; boolean `never` `uncertain`.

Immunizations and screenings. `category` is `immunization` or `screening`; `status` is `given`, `refused`, `ineligible`, `external` (completed elsewhere) or `unknown`; `statusText` then has the stored text. When no status is stored, it is `unknown` too, without a `statusText`. The clinic's list has entries that ask for a history, such as smoking. Their `status` is `yes`, `no`, `previous` or `unknown`. As an input, `status` keeps one of these. `order` is `oldest` (default) or `newest`. `withExtension` and `extensionValue` keep only those that carry this detail, for example those of one episode.

`types` finds the same preventions as the reminders and flowsheets of CARLOS: those recorded under one of these types, under a former name of it, or under a general name of the vaccine catalogue that stands for it. In the last case the SNOMED code of the record must agree too. With another code, or without one, the vaccine is not in the rows. Its `type` stays the recorded name.

The vaccine catalogue can have no unique code for the name under which a vaccine was recorded. Such a vaccine is an `immunization`, `name` is the recorded name, and `uncertain` is true. The result then has a message with these names, which the page shows: "Catalogue match uncertain. Check the original record." A paper that lists vaccines says it with `uncertain`.

`dateText` is what is known of the date: `yyyy-MM-dd`, `yyyy-MM` or `yyyy`. `date` has a value only when the whole day is known, so a calculation says nothing instead of something wrong. In the order, a month or a year stands where it begins.

### `form.earlier@1` (read, `_form` r)

In: `=form: text`, `=fields: texts`, `=group?: text`, `=distinctBy?: text`, `=changes?: boolean`, `=order?: text`, `=limit?: decimal`.
Rows: text `id` `row` `author` `origin` `answer.*`; date `created` `edited`; boolean `withheld` `more`.

Answers of records that the patient already has, of this form or of another installed one, newest first. In a saved record of this form, only those before it. Of another form all records count, also those that were saved after the open one, so the first row is its newest record. A form that needs to tell this shows `created` or `edited`. With `group`, one row for each entry of this repeating group. A record without an entry gives no row, so the list can be empty although an older record has some. `limit` is 1 to 50 records, by default 1. When older records are left at that point, every row says `more`.

`order` says what "newest" means. With `edited` (default) it is the record that was saved last. With `created` it is the one that was begun last: an old record that is saved once more stays an old one. Some original pages choose the record of another form in this way. The order holds over all records that are read, also those of merged charts, and it decides which ones are before the open record, and what `distinctBy` and `changes` take for newer.

With `created`, only the day of creation counts, because the old tables have no time. Records of the same day are equal, also when the engine knows the time of one of them. A record without a day of creation stands at the date and time of its last save, so before those that were begun on that day. One without either stands last. Of equal records, the one with the highest number comes first, also when they are from different tables or charts, and of the same number the one that was saved last. Each table counts on its own: when a form has old tables and a storage of its own, the number does not tell which of two records of the same day is the newer one.

When one of the questions has no readable place at this site, for example because its table is missing or not granted, the operation fails as soon as there is a record to read. Such a question is never given as unanswered.

`distinctBy` keeps the newest record of each value of this answer. It reads back through all records until `limit` values are found. Records without this answer are left out. When a record on the way cannot be read, the operation fails, because its value could be one that the rows lack.

`changes` tells how these answers came about. It gives the open version first, or the newest one when none is open; then every earlier version in which one of `fields` differs from the version before it; and the first version of each record. An empty answer and none are the same. Versions with the same day of creation are one record, also when two records were really begun on that day. `limit` counts these rows, and all versions are looked at until it is reached. When there are earlier rows, every row says `more` and the result has a message, which the page shows beside the rows. On paper only a plot shows such a message: a report that prints the rows in a table prints its own words when they say `more`. `changes` does not go together with `group` or `distinctBy`.

When the patient has other records of this form that the user may not see, every row says `withheld` and the result has a message. When no other row is left, the result is `denied`. A plot that shows values of this operation then says itself, on the page and on paper, that measurements are missing, in the words of the engine: they name no form, and `unavailable` of the package is not used. A form that holds nothing for this patient is never mentioned. A plot shows the message of every other result behind it as well, such as the one about a reading in another unit.

`origin` is that of the revision itself: `carlos` when it was saved here with a native form, the name of a verified import such as `oscar19`, or `unknown`, also for the earlier pages of CARLOS.

### `form.recorded@1` (read, `_form` r)

In: `=source: text`, `=columns?: texts`, `=order?: text`.
One row: text `id` `value.*`; date `date`.

The number of one row of a source, for example the number under which the patient takes part in a study, and its named columns. No installed form has to know the source. The site describes the source in `inventory.json` and grants it to the package (`sources` in `policy.json`). `order` is `newest` (default) or `oldest`. An empty column stays empty: another row never supplies it.

### `episode.current@1` (read, `_form` r)

In: `=type: text`, `id?: text`.
One row: text `id` `state` `providerNumber`; date `startDate` `dueDate`; boolean `closed`.

The open episode of a type, such as a pregnancy or a rehabilitation programme, or the one with `id`, also when it has ended. A date before the year 1900 is not given: it is a zero date or a typing mistake. `state` and `closed` are missing when no state is stored. Such an episode counts as open, because nobody has closed it.

### `episode.list@1` (read, `_form` r)

In: `=type: text`.
Rows: text `id` `state` `providerNumber`; date `startDate` `dueDate`.

Every open episode of a type, the one that began first at the top. One without a stored state is among them, without `state`. There should be one at most, but older programs could open several. `episode.current@1` then fails instead of choosing one; with this list the clinician can say which one is meant.

### `document.linked@1` (read, `_lab` r)

In: `=kind: text`, `=linkedOnly?: boolean`, `=limit?: decimal`.
Rows: text `id` `name` `status`; date `date`; boolean `linked`.

Laboratory reports of the patient (`kind` is `labReport`), newest first, and which of them are linked to the open record. `limit` is 1 to 200, by default 50, and there is no word about more. `linkedOnly` gives only the linked ones. A [mark in the chart](runtime.md#lists-of-saved-forms) needs it.

### `careTeam.member@1` (read, `_demographic` r)

In: `=role: text`, `=noteName?: text`, `=notePhone?: text`, `=noteFax?: text`.
Rows: text `name` `phone` `fax` `source`.

Members of the care team who have the role, the one added last first (`source` is `team`). The number of a member belongs to a provider, a specialist or an external contact, and is only looked up in that directory. A member whom it does not name gives no row. When the team names nobody, the labels in the note of the chart are read, as in "Role: name, P: phone, F: fax" (`source` is `note`). Phone and fax count only on the line of the name, after it and before the next label.

### `directory.orderingPractitioner@1` (read, `_demographic` r)

In: `=siteOverride: text`, `=unnumbered: text`, `=requireChartProvider?: boolean`.
One row: text `name` `billingNumber` `specialty` `siteNumber` `source` `warning` `siteWarning`.

Clinician in whose name a new order is made. All values describe one person. The first that applies:

| `source` | Person | When |
|---|---|---|
| `site` | The clinician of the site settings, with `siteNumber` as the site wrote it | `siteOverride` is `pair` and both settings are present |
| `user` | Signed-in user | The user has a billing number |
| `chartProvider` | Most responsible provider, with `warning` `chartProviderNumber` | That provider has a billing number |
| `none` | Nobody, with `warning` `noNumber`. `unnumbered` says whether the `name` of the user is given (`user`) or not (`blank`) | Otherwise |

`specialty` is missing when it is not recorded or malformed. How a requisition prints number and specialty is an expression of its package. With `requireChartProvider`, a chart without a provider gives only the `warning` `noChartProvider`. `siteWarning` `siteSettingIncomplete` says that only one of the two settings is present. A saved order keeps its clinician, so the operation is refused there.

### `billing.services@1` (read, `_billing` r)

In: `=codes: texts`, `since?: date`, `=limit?: decimal`.
Rows: text `code`; date `date`.

When services with one of the fee codes were billed: the day of the service, or of its claim. Every place in which the provinces keep claims is read. Deleted claims and items do not count. Newest first and undated ones last. `limit` is 1 to 500, by default 100.

### `billing.claims@1` (read, `_billing` r)

In: nothing.
Rows: text `number` `diagnosis` `bodyPart` `side` `natureOfInjury` `employer` `employerAddress` `employerCity` `employerArea` `employerPhone`; date `injuryDate`.

Different injury claims of the patient that have a claim number. British Columbia only.

### `billing.employers@1` (read, `_billing` r)

In: nothing.
Rows: text `name` `address` `city` `area` `phone`.

Different employers of earlier injury claims. British Columbia only.

## Lookup operations

### `measurement.type@1` (lookup, `_measurement` r)

In: `types: texts`, `instructions: texts`, `=wordings?: rows`.
Rows: text `type` `name` `description` `instruction` `rule`; decimal `least` `most` `longest`; boolean `numeric`.

Wording and limits that the clinic configured for measurement types, one row for each definition that fits. `instructions` and `wordings` are the same as for `measurement.latest@1`: with `any` a package that reads `least` or `most` also has to read `instruction`.

### `directory.provider@1` (lookup, right of the open form r)

In: `number?: text`, `query?: text`, `=type?: text`, `=active?: boolean`, `=withNumber?: texts`, `=limit?: decimal`.
Rows: text `number` `lastName` `firstName` `formattedName` `title` `type` `specialty` `phone` `fax` `ohipNumber` `rmaNumber` `billingNumber` `hsoNumber` `practitionerNumber`; boolean `active` `more`.

People who work at the site, by name. `number` finds one person, also somebody who has left. `query` is the beginning of `Last, First`. `active` is true unless the package says otherwise. `withNumber` keeps those who have at least one of the numbers that it names, for example `["ohipNumber", "hsoNumber"]`. `limit` is 1 to 1000, by default 500.

### `directory.specialist@1` (lookup, right of the open form r)

In: `query~: text`, `number?: text`, `specialty?: text`.
Rows: text `id` `number` `lastName` `firstName` `formattedName` `title` `address` `phone` `fax` `specialty` `warning`; boolean `more`.

Referral directory of the site by name, at most 200 entries; `more` says that there are others. `query` is `Last, First`, each a part of the name. Without a comma it finds the entries that have each of its words in the name, the specialty or the referral number, and an empty one finds the whole directory. `specialty` is a part of the specialty. Entries that the clinic has hidden are not listed.

A referral `number` gives one row, or none when nobody has it. Zeros at its beginning do not count, unless an entry has exactly this text, and a hidden entry counts only when no other one has the number. When it belongs to different people, the row has only the `number` as it was asked for and the `warning` `sharedNumber`. When all its entries are the same person, for example with two offices, the row has what they agree on and the `warning` `severalEntries`: the clinician has to choose the rest.

### `directory.letterhead@1` (lookup, right of the open form r)

In: `=kinds?: texts`.
Rows: text `code` `kind` `name` `address` `city` `province` `postal` `fullAddress` `phone` `fax`.

Senders that a letter can carry: `clinic` (code `-1`), `provider` (code is the provider number) and `program` (code `prog_<id>`). All of them unless `kinds` says otherwise. Addresses follow the rules of the consultation request, and programs are offered when the site offers them there (`consultation_program_letterhead_enabled`).

### `code.search@1` (lookup, right of the open form r)

In: `=system: text`, `query?: text`, `=exact?: boolean`, `=limit?: decimal`.
Rows: text `code` `description` `group` `note`; boolean `inactive` `more`.

`system` is `icd9`, `diagnosis` or `fee` (codes of the billing region), and in British Columbia `bodyPart`, `natureOfInjury` or `injurySide`. A search finds the text anywhere in a code or description. Fewer than two characters find nothing. Inactive diagnoses are not offered. `exact` gives only the code itself, for the description of a stored code, also when it is `inactive` now. `limit` is 1 to 500, by default 100.

### `preset.answers@1` (lookup, right of the open form r)

In: `name: text`.
Rows: text `question` `value` `issue`; texts `values`; boolean `checked`.

Answers that the clinic keeps under a name. A question with two different values has the `issue` `conflict`, no `value`, and all its `values` in the order in which they were entered. Texts that all mean ticked, or all mean not ticked, are no contradiction: `checked` says it, and `value` is the first of them.

### `medication.writtenRepeats@1` (lookup, right of the open form r)

In: `prescriptions!: texts`, `repeats!: texts`.
Rows: text `prescription` `repeats` `written`.

Compares the repeats that are written in the text of a prescription (`Qty:30 Repeats:2`, also in the other languages, `none` or `no refills`) with the recorded number, by the rule of the prescription module. The two lists are columns of one group, and entries can be missing. Each entry whose text says something else gives a row with its two texts, unchanged, and what is `written`. An entry without a recorded number gives none. It is for medications that a form has saved: with `review`, `medication.list` says the same of those in the chart.

## Write operations

A write in `behaviour.operations` needs `"load": "demand"`, and the command that invokes it needs a `confirm` step before it.

A write is executed inside the transaction that saves the revision and is recorded in the same receipt, so a repeated request returns the first result and never writes twice. A write that belongs to another system is queued in the delivery table and shown as pending until it is confirmed.

`Changes` names the reads whose earlier results can be out of date after the write. When a save has made such a write, the engine reads again what its effects need for the next save (see `runtime.md`). A package does not have to ask for it.

### `measurement.append@1` (write, `_measurement` w)

In: `type: text`, `value: text`, `date: date`, `instruction!: text`, `comments~: text`, `=wordings?: rows`, `=definitions?: rows`.
One row: text `id` `leftOut`.
Changes: `measurement.history@1` `measurement.latest@1` `measurement.type@1`.

`instruction` tells the unit, so it is the one in which the form asks for the value, for example `in kg`, or empty when the measurement has none. The reading is filed only under a measurement of the clinic with this instruction. When the clinic has the type only with another one, for example `in lbs`, nothing is saved, and the clinician reads both instructions. The value is never converted, and never filed under another instruction.

`wordings` lists other instructions of clinics that mean the same unit, as for `measurement.latest@1`. The one of the form comes first, then these in their order, and the reading gets the words of the clinic. With `"instruction": "in kg"` and `"wordings": [{"type": "WT", "instruction": "kg"}]` a clinic whose weight says `Kg` files it as `Kg`.

`date` is the day of the measurement, for example one that the clinician has chosen, and is kept as the day of observation. The time of entry is always now. A day in the future and one before the birth of the patient are refused, and the clinician reads which measurement it is.

The clinic's own rule for the type decides what is accepted. The chart keeps the same reading of a day once, whoever saves the form again. A reading that was removed from the chart does not come back because the form is saved again: `leftOut` is then the name of the measurement, the clinician is told, and the form is saved. A reading that the clinician enters or changes in this window is added, also when an equal one was removed before.

A form only adds readings. It never changes or removes one, so a value that is corrected after it was filed is in the chart twice, and a value that is removed from the form stays in the chart. Such a reading is corrected or removed in the measurements of the chart. When an effect has filed the earlier value of this record and the chart still has it, the clinician reads after the save that it is still there, with its value and its day. After a reading that a command files, and after a change that was first saved by the timer and in another window by the clinician, nobody is told.

`definitions` is for a package that brings its own measurements. A clinic that has the `type` of an entry neither with its `instruction` nor with one of the `wordings` gets it with the first reading, and the rule of the entry decides. Where the clinic has the measurement, its own rule decides, unless the entry says `replaces`.

| Field | Meaning |
|---|---|
| `type`, `instruction` | The measurement. Without `instruction` it has none |
| `name`, `description` | What the measurement pages show. `description` is `name` when it is left out |
| `rule` | Name of the rule, for example `Numeric Value: 0 to 300`. The clinic's equal rule is used again |
| `least`, `most` | Limits of a number, inclusive |
| `words` | The accepted words, separated by <code>&#124;</code> |
| `pressure`: `true` | Systolic and diastolic, for example `120/80` |
| `date`: `true` | A date, year-month-day |
| `replaces`: `true` | This rule also decides where the clinic has the measurement with another rule. The clinic's rule is not changed |

An entry has at most one kind of limit. Without one it accepts every text of up to 255 characters.

The types are those of the clinic (Administration, Measurements). A new installation has, among others, `WT` with the instruction `in kg` (0 to 300), `HT` with `in cm` (0 to 300) and `BP` with `sitting position` (a text such as `120/80`). The rule of the clinic holds for the reading, so keep the limits of the question within it, or read them with `measurement.type@1`.

To file a value only when somebody entered it here, offer the reading of the chart as a suggestion and name the question in `edited` of the effect. A suggestion that is confirmed unchanged is stored in the form and not filed again:

```json
{"operations": {"lastWeight": {"operation": "measurement.latest@1", "input": {"types": ["WT"], "instructions": ["in kg"]}}},
 "prefill": [{"item": "weight", "value": {"number": {"result": "lastWeight", "field": "value"}}, "record": "offered"}],
 "effects": [{"id": "weightToChart", "operation": "measurement.append@1", "on": ["saveExit"], "edited": ["weight"], "when": {"answered": {"item": "weight"}},
  "input": {"type": "WT", "instruction": "in kg", "value": {"text": {"item": "weight"}}, "date": {"item": "visitDate"}}}]}
```

### `prevention.append@1` (write, `_prevention` w)

In: `=type: text`, `status: text`, `provider: text`, `date?: date`, `dateText?: text`, `nextDate~: date`, `never~: boolean`, `extension.*~: text`, `=unlisted?: boolean`, `=withExtension?: text`, `=episodeType?: text`.
One row: text `id`.
Changes: `prevention.list@1`.

`status` is `given`, `refused`, `ineligible` or `external`. `provider` is a provider number, or `-1` for somebody else, with the name in `extension.providerName`. Without a name the prevention is stored as the screens of the chart store it, and nobody can tell from it who gave it. A form that does not ask for the name therefore says so to the clinician. The type must be in the clinic's prevention list unless `unlisted` says that it has its own screens. A form that offers several types has one operation for each, with `when`.

Each prevention has either a `date` or a `dateText`. The compiler does not check this: a package that gives neither of them, or both, is refused when it writes, so its tests have to add a prevention once. `dateText` is a day `yyyy-MM-dd`, or only what is known of it: a month `yyyy-MM` or a year `yyyy`. `prevention.list` gives the date back in the same way, so a prevention that is corrected keeps what was known. A prevention date after today or before the birth of the patient (compared at the granularity of a partial date) is refused; `nextDate` may be in the future.

`withExtension` names a detail that must have a value. With `episodeType` this value is the `id` of an episode of that type; a prevention is not added to an episode that is closed or of another patient.

### `prevention.retire@1` (write, `_prevention` w)

In: `id: text`, `=types: texts`, `=withExtension?: text`, `extensionValue?: text`, `=episodeType?: text`.
One row: text `id`.
Changes: `prevention.list@1`.

Marks one prevention of the named types as deleted; `types` means the same as in `prevention.list@1`. With `withExtension` it must carry `extensionValue` in this detail. With `episodeType` this value is the `id` of an episode of that type and of this patient. It can be closed, so that a mistake can still be corrected. A form whose preventions belong to an episode gives all three.

### `episode.advance@1` (write, `_form` w)

In: `=type: text`, `=states: texts`, `state: text`, `id?: text`, `readState~: text`, `dueDate~: date`, `=setsDueDate?: boolean`.
One row: text `id` `state`.
Changes: `episode.current@1` `episode.list@1`.

Without `id` it opens an episode; one type has at most one open episode, and one without a stored state counts as open. With `id` it brings the open episode to `state`, which must be one of `states`. State `C` closes it for good, also for a save that is under way in another window. Other screens change the state too: give in `readState` the state that the page has read. When another one is stored by now, it stays if the page did not change the state, and the clinician is told; otherwise the save is refused. `state` in the row is the one that the episode has afterwards. An existing due date is replaced only with `setsDueDate`, and removed when `dueDate` then has no value; `when` limits this to a save that changed the question. A due date before the year 1900 or after 9999 changes nothing, and the clinician is told; a new episode then has none. Give the question a range, so that the user sees the mistake earlier.

### `encounter.append@1` (write, `_form` w)

In: `text: text`.
One row: text `text`.

Text that the browser offers to the chart note that is open next to the form. The server stores nothing: the note editor has its own lock, privilege and signature.

### `medication.review@1` (write, `_rx` r, `_demographic` r)

In: `listVersion~: text`, `versions~: texts`, `products~: texts`, `directions~: texts`, `reasons~: texts`, `allergyVersion~: text`, `=withAllergies?: boolean`.
One row: text `id`; decimal `medications`.

Confirms that the chart still has exactly the medications, and with `withAllergies` the allergies (which also requires `_allergy` r), that the clinician saw. Otherwise the save is refused. Every medication of the chart has to be in `versions` exactly once, and an entry without a version is what the patient reported. `listVersion` is a second check, for a page that shows the list as it was read once. The saved revision is the snapshot; the chart is not changed.

### `requisition.link@1` (write, `_lab` w)

In: `report: text`, `requested: date`.
One row: text `id`.
Changes: `document.linked@1`.

Links the saved request to the laboratory report that answers it. A report answers one request. It needs the number of the saved request, so no answer can take its result.

### `billing.claimReport@1` (write, `_billing` w, `_demographic` r)

In: `=kind: text`, `provider: text`, `serviceDate: date`, `injuryDate: date`, `returnDate~: date`, `estimateDate~: date`, `needed~: boolean`, `field.*~: text`.
One row: text `id`.
Changes: `billing.claims@1` `billing.employers@1`.

Hands an injury report to the billing module. `kind` is `workSafeBc`. `field.*` are the field names of the insurer; the billing module checks them.

## Links

`behaviour.links.<name>.to` is a target of this list. A package cannot give an address. A link is not shown when the user lacks the privilege or when a bound parameter has no value.

| Target | Parameters | Needs | Opens |
|---|---|---|---|
| `encounter` | | `_eChart` r | Encounter of the patient |
| `consultation.new` | | `_eChart` r, `_con` w | New consultation request |
| `measurement.history` | `type?: text` | `_measurement` r | Readings of one type or of all |
| `medication.list` | | `_rx` r | Medications |
| `prevention.list` | | `_prevention` r | Preventions |
| `prevention.planner` | | `_form` r | Preventive care planner of CARLOS (`/decision/annualreview/annualreviewplanner`) with the open record |
| `lab.results` | | `_lab` r | Cumulative laboratory results |
| `careTeam` | | `_demographic` r | Care team |
| `form` | `=name: text`, `record?: text` | `_form` r | A new record of another form, or its record with this number. `name` is the one in the form list of the site or of an installed package. When the site knows no such form there is no link |
| `form.history` | | right of the open form r | Saved records of this form |
| `form.view` | `page?: text` | right of the open form r | This saved record only to read, at this page, in a window beside the one in which it is edited. The window says that it is a view and of which save. Before the first save there is nothing to show, so the command that opens it has `"saved": true` |
| `billing.new` | `date?: date`, `claimReport?: text` | `_billing` r | New bill, of the given day or of today |
| `asset` | `=path: text` | | PDF or image of the package |
| `reference` | `=name: text`, `=topic?: text` | | Page of the site's own references: the one row of the property table with this name, which has to be a plain web address (`https`, or `http` on older sites), and a topic below it. Without such a row there is no link, and nothing but the topic is sent |
