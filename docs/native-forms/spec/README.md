# CARLOS native form specification v1

[JSON Schemas](../../../src/main/resources/native-forms/spec/v1/) · [Expressions](expressions.md) · [Clinical operations](operations.md) · [Runtime and storage](runtime.md) · [Handoff](../engine-handoff.md)

A native form is a directory of JSON files. CARLOS checks it, compiles it to an immutable plan and interprets that plan. No class, page, script, stylesheet, route, table or setting in CARLOS belongs to one form. The schemas in `src/main/resources/native-forms/spec/v1` are the contract: the same files validate a package at installation and an author's draft on a desk.

## Files of a package

| File | Holds |
|---|---|
| `manifest.json` | Identity, release, licence, the operations used, and the SHA-256 of every other file |
| `LICENSE.md`, `NOTICE.md` | Rights. Strict JSON has no comments, so notices live here |
| `assets/questionnaire.json` | FHIR R4 Questionnaire with the sole profile `…/native-questionnaire\|1.0.0`. **It defines every question**: `linkId`, type, wording, options, required, read-only, maximum length, repeating groups |
| `native-layout` extension of that file | Base64 of `{format:1, layout, companions}`. `layout` places the questions. `companions` binds the next files by path and SHA-256 |
| `assets/registration.json` | Names, what the chart offers, original addresses, extra access limits |
| `assets/behaviour.json` | Initial values, calculations, dependencies, checks, commands, clinical operations |
| `assets/storage.json` | `{"format":1,"backend":"generic"}` for a new form, or the mapping to a granted historical source |
| `assets/reports.json` | Optional. Paper pages, coordinates, plots, document sheets |
| `assets/locale/<language>.json` | Optional reviewed wording |
| `assets/…` | Optional PNG, JPEG and PDF assets that the layout or a report names |

Every file must be listed in the manifest, and every listed file must be used. Working files of an author (`authoring/`, review notes, inventories) stay in the source repository and are not installed. Files are UTF-8 strict JSON: duplicate keys, trailing text, comments and non-finite numbers are refused. The [limits](#limits) are listed below.

Three version numbers are independent: the specification (`1.0.0`), the clinical release of the form (`Questionnaire.version` = `manifest.release`) and the manifest digest that identifies exact bytes.

### Questions

`item[]` is one group per page (`page-1`, `page-2`, …). Its children are questions of type `boolean`, `string`, `text`, `date`, `decimal`, `choice`, or a **repeating group**: `type: group`, `repeats: true`, whose children are questions. Repeating groups do not nest. An information page is a `display` item. This repeating group is an addition to profile 1.0.0: every Questionnaire that was valid before is still valid and means the same. A clinician can add 50 rows. The standard extension `http://hl7.org/fhir/StructureDefinition/questionnaire-maxOccurs` with a `valueInteger` from 1 to 1000 on the group states another number (`"max"` in `form.json` of the [author tools](#author-tools)).

* `boolean` has three states: yes, no, not answered. A radio button of an original form that owns its own column is a boolean; `behaviour.choices` says which ones exclude each other. A radio group that owns one column is a `choice`; the layout places each option with `{"kind":"field","item":…,"option":code}`.
* `choice` options are `valueCoding` with system, code and display. The code is what is stored. `controls.<linkId>.choices` gives an option other words by its code, for example `{"phone": {"text": "byTelephone"}}`; an option without an entry shows its `display`. The page uses these words wherever it shows the answer, also for a screen reader, and so does a report sheet that repeats the page. Marks on a paper, exports, the history and the stored copy keep `display`, so that they read the same in every language.
* `string`/`text` with `controls.<linkId>.date` or `.number` is an original free-text column that normally holds a date or number. Any stored text is kept and shown. Such a date is typed, shown and stored with `order` (default `year-first`) and the separator `/` (default) or `-`. A `date` question can be typed and shown in the same ways, with `-` as the default, and is always stored as `yyyy-MM-dd`. `accept` of a text is `date`, `partial` (also a year, or a year and a month) or `text` (anything). For the last two `writes` is what the calendar enters instead of a full date, for example `MMM yyyy`.
* `text` is the name of the question in messages, on generated pages and on paper. A question without it is called by the `label` of its control, which can have a translation, and otherwise by its `linkId`.
* The page and the server show the `message` of a check or a requirement as it stands, with the number of the row where it is about one. They put no name before it, so it has to say which question it means. In a list the sentence itself leads to the question.
* The sign for decimals is the point, on the screen, on paper and in what is stored. On a page in French, Spanish, Polish or Portuguese a `decimal` question also takes one comma, and shows it as a point. In English a comma is refused, because `1,000` is a thousand there. A text question keeps what is typed.
* A column for whole numbers, decimal numbers or dates needs a question of type `decimal` or `date`: it would refuse other typed text only at the save. The compiler sees this when the field states its `codec`. It does not know the live columns, so an author compares the others with the table.
* A tick box whose column holds text has the codec `flagText`: `yes` and `no` are the texts that are written. `readAsYes` lists further texts that are read as chosen, because another program or an import wrote them, for example `["on", "true", "1"]`. `ignoreCase` holds for all of them. A stored text that is none of these stays visible as it is and is not taken for a chosen or an empty box. An answer that nobody edits keeps its stored text.
* `maxLength` belongs to the question, not to its control. `counter` only shows how much room the paper has.

### Layout

`layout.pages[i]` corresponds to `item[i]`. Every question is placed by exactly one `field` node (one per option for a `choice` shown as radio buttons), on its own page. A `mirror` shows or edits the same answer elsewhere. `text`, `value`, `button`, `icon`, `image`, `repeat`, `each`, `plot` and `element` complete the vocabulary. `element` uses a closed tag, attribute and CSS property list. There is no HTML, script, URL or event handler text anywhere.

An `image` with an empty `alt` is a decoration. Any other belongs to the content, and so does the background of a `plot`: when it cannot be loaded, the page says so in its place, in a notice and on its own paper, and draws no points of the plot. So write in `alt` what the picture is, not "image".

`layout.styles` is the form's own appearance. A selector is made of element names, class names, `[type=…]`, `:is() :not() :has() :first-child :last-child :nth-child() :checked :disabled :focus :hover`, and the combinators ` `, `>`, `+`, `~`. It is always applied inside the sheet, so it cannot reach the CARLOS page around it.

`sheet.look` is `carlos` or `plain`. `carlos`, the default, draws controls, tables and tabs like the rest of CARLOS. `plain` starts from the browser's own defaults, for a form whose `styles` describe its complete appearance.

`patientLine` says where CARLOS shows its own line with the name, sex and age of the patient. Without the key it stands above the form on the screen and above every page that the browser prints, so that no sheet can end in the wrong chart. `"patientLine": "screen"` leaves it off the paper. Use it only for a printed page that goes to a third party, such as a letter, an invoice or an order, and only when that page names the patient itself. There is no other value.

A style value can use the functions `rgb`, `rgba`, `hsl`, `hsla`, `calc`, `min`, `max`, `clamp`, `round`, `minmax`, `repeat`, `fit-content`, the linear and radial gradients, and `translate`, `scale`, `rotate`, `skew` and `matrix`. No other function is accepted, because several others load a file. The list is the pattern of `$defs.style` in the layout schema; the browser checks the same one. `position` can be `static`, `relative` or `absolute`. `display: none` and a `visibility` other than `visible` are only for `"media": "print"`: something that is not always shown needs `when`, so that a recorded answer is never hidden without a notice. For the same reason `opacity` and the arguments of `scale` cannot be zero, and neither can the width, height or font size of a `field` or `mirror`, whose `type` attribute belongs to the engine. `src/test/resources/native-forms/style-cases.json` has the shared cases.

**Words in the language of the reader.** A text of the page is literal or `{"text": key}` with a key of the package locale files. That holds as well for the attributes `title`, `placeholder` and `aria-label`, for `blank` of a select, for the entries of `choices` and for the `label` of a suggestion; these five take no values to fill in. A key has to exist in the language of the package. Where the file of another language lacks it, the page shows the words of the package's language.

`navigation` and `actions` are declarations. `style: custom` means that the page tree contains its own page buttons.

**The first page.** `navigation.initial` is an expression that gives the id of the page that opens first, for example the page of the current trimester. When it is absent, gives nothing, or names a page whose `when` is false, the form opens on the page that the address, the entry or the last save names (`record.page` in the page data, null when none of them names one), and else on the first page that is open.

**Short form.** A new form needs no design work: a page without `items` shows its questions in order with their wording and the default control of their type, repeating groups as tables with Add, Remove, Up and Down, and the standard action bar. The defaults are `yesno` for a boolean, `text`, `textarea`, `date`, `number` for their types, and `select` for a choice, or `radio` when the layout places its options one by one. The generated page has the classes `nf-question`, `nf-label`, `nf-options`, `nf-option`, `nf-rows`, `nf-row-actions` and `nf-row-add`, which a package cannot style: its own class names never meet them. A report sheet with neither `marks` nor `body` lists every question with its answer.

### Commands

Built in: `save`, `saveExit`, `exit`, `print` (browser print), `nextPage`, `previousPage`, `refreshChart`, `help` (name, edition and release of the form), `page` with argument `page`, and `rowAdd`, `rowRemove`, `rowUp`, `rowDown` with argument `group`; the last three belong inside the `repeat` of that group. A package cannot redefine them. Others are written in `behaviour.commands` as a list of steps. `with` passes arguments, so one command can serve many cells:

```json
{"commands": {"pick": {"arguments": {"target": "item"}, "steps": [
   {"do": "choose", "options": ["+ve", "-ve", "N/A"], "as": "picked"},
   {"do": "assign", "assign": [{"item": {"var": "target"}, "value": {"var": "picked"}}]}]}}}
```
```json
{"kind": "field", "item": "proteinWeek12", "commands": {"doubleClick": {"name": "pick", "with": {"target": "proteinWeek12"}}}}
```

`lifecycle.autosave.mode` is `draft` (private until somebody saves), `revision` or `off`. A package that says nothing about it has `draft`: when a session ends, what was typed is still there. The page always gets the mode that applies. With `off` everything since the last save is lost with the session. A timed revision is a submission `save`, so `completeOn` cannot list `save` with it, and neither can the package say `readOnlyAfterSave`: the clock cannot know that a form is complete, or that nobody will change it again. `draft` goes with both.

`lifecycle.confirmSave` holds the question for each submission that asks before it saves, such as `{"save": "Save this form?", "saveExit": {"text": "saveAndClose"}}`. A submission without an entry saves at once. Timed saves never ask, and neither does the save that a step carries out by itself, such as `"save": "changed"` before a print. A save that the user chooses in the [question before a print](runtime.md#paper) asks like the button Save.

A check with `change` in `on` runs when the clinician has finished with one of its questions, and when one of them has got a new result. What it finds stands beside that question. Only a check with the severity `error` looks like an error there.

`behaviour.events` starts a command on `open`, `change`, `click`, `doubleClick`, `focus`, `leave` or `key` of the listed questions. Its arguments can use `{"var": "item"}`, the question at which the event happened.

A command of `open` runs once, at the opening. When an operation of the opening gives its rows later, the commands of `open` that use its result run again from their first step, and no others: after "Try again", and after the save that turns a new record into a saved one, for the operations whose `when` has become true with it. So a command that waits for a result does nothing else. A save that ends the work reads nothing. The page waits with it while a question that such a command changes has an answer that is not saved, so that nothing the clinician entered is replaced.

`on` of a check or of a requirement names the moments at which it is looked at; without it that is `save`. `leavePage` is the moment before any other page opens. `nextPage` is only the command of that name, which is also the Next button of the navigation: going back, a tab and a command with a `page` step do not ask, as on the original pages. Both look at the questions of the page that is left, and only the browser does so: the server checks `save`, `complete` and `print`. An `error` check that looks at a question before Next also stops at an entry that cannot be read. A `confirm` or `warning` check of the package speaks at every Next and at every save, as often as it applies. Only two notices of the engine itself, about a name that was shortened and about a chart that could not be read, are shown once for the same answers.

**Rules that clear.** A dependency with `"otherwise": "clear"` takes an answer away when its condition ends. The condition must not follow from the answers that it clears, neither at once nor through a calculation, a copy or another such rule: the answer would go and come back without end. Two answers that clear each other are refused for the same reason; for yes or no questions there is `choices`. What the form fills in by itself cannot be cleared either, because it would be filled in again: a condition of a calculated answer belongs into the calculation, `{"if": [condition, value, null]}`, and that of a copy into its `when`. A calculation with `"mode": "command"` can be cleared. Answers with the relation `mirror` are one answer in several places, so a rule that clears one of them has to clear all of them, and none of them can be calculated or copied as well: calculate one question and copy it into the others.

**When an operation is loaded.** `when` of an operation belongs to `"load": "open"`: it is asked at the opening, and again after the save that turns a new record into a saved one. With `"load": "demand"` a command decides, so the condition is the `when` of its step.

The step `help` shows its content in a dialog. With `window` it opens in a window of its own, which stays beside the form and follows the answers.

**A window for entries.** The step `enter` opens a window with fields of its own, for something that belongs elsewhere in the chart and has no place in the record, such as one injection:

```json
{"do": "enter", "title": "Injection", "as": "entry", "accept": "Save injection", "operation": "addInjection",
 "sections": [{"title": "Result", "fields": [
   {"id": "status", "label": "Status", "type": "choice", "control": "radio", "value": "given", "required": true,
    "options": [{"label": "Completed", "value": "given"}, {"label": "Refused", "value": "refused"}]},
   {"id": "provider", "label": "Provider", "type": "choice", "required": true, "value": {"fact": "provider.number"},
    "from": {"rows": {"result": "colleagues"}, "label": {"var": "row", "field": "formattedName"}, "value": {"var": "row", "field": "number"}},
    "options": [{"label": "Other", "value": "-1"}]},
   {"id": "name", "label": "Name", "type": "text", "maxLength": 60, "required": true, "when": {"eq": [{"var": "entry", "field": "provider"}, "-1"]}}]}],
 "input": {"status": {"var": "entry", "field": "status"}, "provider": {"var": "entry", "field": "provider"}, "extension.providerName": {"var": "entry", "field": "name"}}}
```

* The entries are never part of the record: not in an answer, a draft, the history or a report. They are gone when the window closes, and a window with changed entries asks before it closes.
* A field whose `when` is false is not offered and has no value. An input that reads nothing but such fields is not sent. `when` can read the fields before its own. `value` is what the field holds when the window opens. Rows of `from` stand before the `options`; when they cannot be read, the window says so and still offers the others.
* `type` is `text`, `decimal`, `date`, `partialDate`, `boolean` or `choice`. A `partialDate` takes a day, or only the month or the year of something long ago. Its value is a text, `yyyy-MM-dd`, `yyyy-MM` or `yyyy`, because nobody can calculate with a day that is not known.
* With `operation`, a write of `behaviour.operations`, the button of the window carries it out and is the confirmation, so no step `confirm` is needed. The window stays open with all entries until the write has succeeded. After a refusal it shows the reason. After a lost answer the entries are locked, and only the same request can be repeated, with the same receipt.
* `required`, `maxLength` and the types help the clinician. What decides is the operation: it checks every value again, and what the package fixes there cannot be sent by a window.
* Steps after the window read the entries in the same way, for example to read a list again. If that reading fails, the page says that the entry was saved and that the list is the earlier one.
* Without `operation` the button only closes the window, and the entries are values for the next steps.

A button whose command writes is not offered in a record that is only read, nor to a user who lacks a privilege of that operation.

**Buttons on paper.** A page that the browser prints leaves out its buttons, whatever their styles for the screen say. A style with `"media": "print"` that sets `display` shows one, such as `{"select": ".stamp", "media": "print", "set": {"display": "inline"}}`. A button with the `appearance` `link` or `plain` looks like the other words of the page and is printed with them.

**Printing a part.** `selection` of a step `print` names one of the `selections` of the report. With `"pages": "choose"` the user ticks them instead:

```json
{"do": "print", "report": "record", "pages": "choose", "save": "changed"}
```

The window lists every selection whose `when` is true. The one that has the id of the page on the screen is ticked at first; if none has it, all are. Without a tick nothing can be printed. The paper has the sheets of all ticked selections, each once and in the order of the report. The compiler refuses `choose` for a report with fewer than two selections. The other values of `pages` are for a print without a `report`, which prints the screen.

`save` says what the step does with answers that are not saved: `changed` saves them first, `always` saves in every case, `never` saves nothing by itself. What the page asks before it prints an answer that is not saved, and what stands on such a paper, is in [Paper](runtime.md#paper).

A step whose `when` is false is skipped. Cancelling `confirm`, `choose`, `ask`, `enter` or a choice of pages ends the command without a change. All assignments of one step are calculated first and then applied together as one edit. With `confirmReplace`, which is a question for the clinician, `assign` asks once before it replaces other answers, also those in another box of an exclusive choice. The page adds their number and names. An answer that equals the constant with which `prefill` begins every new record, such as "not discussed", does not count, in a saved record either. After "No", or when one of the questions is locked, the step changes nothing and the command ends. Everything a command assigns is an ordinary edit by the clinician: it marks the form as changed, runs automatic calculations and is checked by the server.

### Copies

`behaviour.copies` lets a question follow another one, always or while `when` is true, for example a postal address that is the same as the home address. The question is locked while it follows. **If several copies to one question are active, the first one in the file decides**, on the screen and on the server. A question with an unconditional copy or a calculation has no further copy.

A copy moves the exact text, and nobody can correct the locked question. So the compiler requires that both questions have the same type and, for dates, the same `order` and separator; that the target accepts every text that the source accepts; and that a choice has an option for each answer of the source. Any answer can be copied into plain text of the same type. A calculation converts between notations; a copy does not.

### Defaults, history and safety rules that no package can change

1. Opening, printing, exporting or refusing a record never writes.
2. Prefill and defaults apply to a new record. A stored record is shown as stored: no recalculation, no recoding, no default.
3. The browser sends only what the clinician changed. The server applies that patch to the revision it locked, so an untouched answer, an unknown code, an unusual flag and a column without a question are copied byte for byte.
4. A stored value that the current definition cannot represent is displayed as stored, marked, and kept until the clinician edits exactly that question.
5. A calculation runs only when the value of one of its inputs really changed. A stored total without its answers is accepted and kept. A locked calculation is recomputed by the server. A submitted result that differs is refused.
6. A recorded answer that a condition has hidden, a region has collapsed or a report has no place for is announced, never silently dropped.
7. Identity copied into a record stays as it was recorded. `live` and `chartRefresh` declare anything else.
8. A failed print, export or lookup is never reported as a failed save, and a failed read is never shown as "no records".
9. Server messages name the question and the rule in the form language, never only "invalid request".
10. A package can only restrict access, except that `right` can name `_billing` for a form that belongs to billing (see below). It cannot grant a privilege, name a table, run SQL, call an address or load code.

## Registration

`entries[0]` is the form. More entries are presets of it: they share its history and differ in `parameters`. `offerNew` and `order` are defaults that the site's Select Forms screen overrides. `aliases.names`, `classes` and `paths` are the original identities. They are matched exactly, must be unique across the installed generation, and select a definition; they never select a file. An address alias states which request parameter carries the patient and the record if they are not `demographic_no` and `formId`.

**The right of a form.** A form is opened with `_form` and `_demographic`: read to see, print and export a record, write to save one, both for the patient. `"right": "_billing"` in `registration.json` puts `_billing` in the place of `_form`, for a form that was always part of billing. It holds for everything of this form: opening, saving, drafts, paper, export, its pictures and its rows in every list and count. So a user who has only `_billing` sees the records of such forms and no others. There is no third value. An operation or a link that reaches into other forms or another part of the chart keeps its own right; one that only serves the open form, such as a code search, asks for the right of that form ([operations.md](operations.md) says which). `access` can add limits to either right. All presentations of a package have the same right, and a record whose package is not installed needs `_form`.

**Addresses and names need a grant.** The compiler cannot know whether an address belongs to a page that CARLOS itself still serves. So the site's [`policy.json`](runtime.md#installed-generation) lists in `addresses` every `aliases.paths[].path` and in `names` every entry of `aliases.names` and `aliases.classes`, like the `operations`, `settings` and `sources`. Without a grant the package is `NOT_APPROVED` and the message names what is missing.

**Words of old records.** A record keeps the words under which it began. `presentations` names an alternate for the origins of the first revision, and the first entry that fits is used: `carlos` is a record that the engine began, `oscar19` a verified import from OSCAR 19, `unknown` a record of the earlier program, for which nobody noted where it was written. These three are all that the engine can tell apart. A later revision has the origin of the record that it continues, also when its answers were edited, so an edit never puts the words of today over an answer to the old ones. A new record always gets the primary presentation. `when` narrows the choice and can read only what stays the same as long as the record exists: a question that nobody can edit and nothing calculates, `origin`, `created` and `savedBefore`. A single sentence that changed needs no alternate: [`savedBefore`](expressions.md) chooses it.

`history.sources` can only name a source that the storage of the package or of one of its alternates reads. The chart would list records of any other source, and none of them could be opened.

A launch parameter is `text`, `integer`, `boolean` or `date`; the value in an entry has to fit its type. It always comes from the address, and is only as trustworthy as that.

## Compilation

The compiler refuses a package before it is served, with the file, JSON pointer and rule that failed and no clinical content. Besides the schemas it checks: digests and the complete file list; one owner per answer; every reference (question, command, operation, message, asset, page, plot, report); expression types; argument types at each use of a command; dependency cycles among calculations, derived values and copies; that the operations and the site and user settings in use equal `requires.operations` and `requires.settings`; that every question has a storage field, or none does for the generic backend; that a prefilled text with a `maxLength` says with `overflow` what happens to a longer value when the clinician cannot edit it; that every question is printed, listed as `unplaced`, or the report is a document sheet that contains it; bounded work.

A locale file cannot use a name below `form.engine.`: those messages belong to CARLOS.

### Limits

| What | Most | Refused as |
|---|---|---|
| Package | 64 MiB, 256 files besides the manifest | `LIMIT` |
| File | 16 MiB, JSON 60 levels deep, a number with 400 decimals | `LIMIT` |
| Image | 34 million pixels, a Letter page at 600 dpi | `LIMIT` |
| Pages | 64 | `SCHEMA` |
| Questions | 10,000 | `LIMIT` |
| Rows of a repeating group | 50, or up to 1,000 as the group states | an edit by the server, `SCHEMA` above 1,000 |
| Layout nodes, texts included | 100,000, and 20,000 in one list | `LIMIT`, `SCHEMA` |
| Expression parts in one file | 20,000 | `LIMIT` |
| One expression | 5,000 parts, 1,000 arguments of an operator, 200 operators deep | `LIMIT` |
| One request | 200,000 evaluated operators and references, 1,000,000 characters in one text | the request |

A part is one JSON value of an expression: an object, a list, a text or a number. In a file the depth of the JSON is reached first, because each operator takes two levels: a calculation can have 28 nested operators. A long ladder of conditions belongs in `cases` or `bands`, which do not nest. A file with 20,000 parts can be evaluated several times within the limit of a request.

`LargePackageUnitTest`, `StrictJsonUnitTest` and `ExpressionFixtureUnitTest` check these numbers at the limit and one above.

## Author tools

`scripts/native-forms/pack.py` makes a package from short files, takes one apart and checks one. Its header describes the commands. `form.json` replaces the Questionnaire, `layout.json` the encoded attachment, and all digests are calculated. An alternate presentation inherits every file that it does not replace, the layout included. `java … VerifyFormsMain check <package directory>…` applies the complete compiler to packages that are not installed, `verify <generation directory>` to a whole generation with its grants and conflicts. The exit code is 0 without a problem, 1 with one, 2 when nothing could be checked; `--json` gives the details.
