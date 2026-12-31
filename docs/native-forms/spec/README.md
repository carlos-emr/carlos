# CARLOS native form specification v1

[JSON Schemas](../../../src/main/resources/native-forms/spec/v1/) · [Expressions](expressions.md) · [Clinical operations](operations.md) · [Runtime and storage](runtime.md) · [Handoff](../engine-handoff.md)

One unsigned ZIP or equivalent directory holds one native form release, including its artwork, printable templates and usage terms. CARLOS checks it, compiles it to an immutable plan and interprets that plan. No class, page, script, stylesheet, route, table or setting in CARLOS belongs to one form. The schemas in `src/main/resources/native-forms/spec/v1` are the contract: the same files validate a package at installation and an author's draft on a desk. Each key that is not explained here has a `$comment` in its schema.

This page follows the way of an author: [begin](#begin), [ordinary wishes](#ordinary-wishes), [questions](#questions), [layout](#layout), [paper](#paper), [commands](#commands), [copies](#copies), [what a missing key means](#what-a-missing-key-means), [registration](#registration), [a second release](#a-second-release), [later versions of CARLOS](#later-versions-of-carlos), [compilation](#compilation) and [tools](#author-tools). `src/…` and `scripts/…` are files in the source of CARLOS.

## Files of a package

| File | Holds |
|---|---|
| `manifest.json` | Identity, release, licence, the operations used, and the SHA-256 of every other file |
| `LICENSE.md`, `NOTICE.md` | Rights. Strict JSON has no comments, so notices live here |
| `assets/questionnaire.json` | FHIR R4 Questionnaire with the sole profile `…/native-questionnaire\|1.0.0`. **It defines every question**: `linkId`, type, wording, options, required, read-only, maximum length, repeating groups |
| `native-layout` extension of that file | Base64 of `{format:1, layout, companions}`. `layout` places the questions. `companions` binds the next files by path and SHA-256 |
| `assets/registration.json` | Names, what the chart offers, original addresses, extra access limits |
| `assets/behaviour.json` | Initial values, calculations, dependencies, checks, commands, clinical operations |
| `assets/storage.json` | `{"format":1}` for a new form, or the mapping to a granted historical source. Omitting the file when authoring emits the original explicit generic spelling |
| `assets/reports.json` | Optional. Paper pages, coordinates, plots, document sheets |
| `assets/locale/<language>.json` | Optional reviewed wording |
| `assets/…` | Optional PNG, JPEG and PDF assets that the layout or a report names |

Every file must be listed in the manifest, and every listed file must be used. Working files of an author (`authoring/`, review notes, inventories) stay in the source repository and are not installed. Files are UTF-8 strict JSON: duplicate keys, trailing text, comments and non-finite numbers are refused. The [limits](#limits) are listed below.

### Package identity and optional metadata

One ZIP contains regular files, with `manifest.json` at the archive root. Use stored or deflated members, unique relative paths with forward slashes, and no enclosing directory, links or encryption. For example, the author supplies `media/print/sheet.pdf`, a report names `assets/print/sheet.pdf`, and the packer includes its bytes under that path. Resolve each reference inside this release only. All presentations share this boundary. The supplied contents define the form. The hashes check the file set and identify exact bytes. No publisher lookup, reference copy, pre-approved digest list or signing key is required. Site access grants remain separate.

| Field | Meaning |
|---|---|
| `format` and `specification` | Package envelope 1 and specification 1.0.0 |
| `formStandard` | The reader for the payload. New packages declare `{"type":"carlos-modular","version":"1.0.0"}`. Original v1 manifests without this field mean the same pair. An unknown type or version stops import. |
| Profile and layout | The Questionnaire declares the versioned native profile. The required layout attachment and every companion declare their own format. |
| `id`, `edition`, `release` | Stable form and edition, then the published revision. `Questionnaire.version` equals `release`. Changing the package bytes requires a new release. |
| Manifest SHA-256 | Exact release identity used by local policy and historical records. Recompressing a ZIP leaves this identity alone. |

An optional top-level `extensions` map in the manifest carries **non-critical metadata only**. Set it in the primary `form.json` to preserve it through pack, unpack and repack. Use up to 16 HTTPS identifiers (maximum 255 characters) under a namespace you control. Each value is an opaque string of 1 to 65,536 characters. For example, `{"extensions":{"https://example.org/forms/publication":"bulletin-17"}}`. These identifiers are never fetched. Unknown entries are ignored at runtime. They cannot add files, enable features, invoke code, supply permissions or establish authenticity. Unknown fields outside this map remain errors.

A future signing profile can allocate an identifier and specify the encoded signing information and exact bytes it covers, excluding its own field, within this envelope. This version neither creates nor verifies signatures. An installation requiring signatures would need a reader and site policy that explicitly enforce that profile. Adding metadata to an already published manifest changes its digest. Preserve the original package. `unpack` sets `legacyManifest: true` in source only to reproduce original v1 bytes. Remove that flag for a new release.

## Begin

Nobody writes the Questionnaire, the attachment or a digest by hand. An author has a directory with short files, and `scripts/native-forms/pack.py` makes the package. Two files are enough: `LICENSE.md` and `form.json`, which holds the identity and the questions (`scripts/native-forms/form.schema.json`).

```json
{"format": 1, "id": "sleep-diary", "edition": "2026", "release": "1.0.0", "title": "FAKE sleep diary",
 "language": "en", "region": "CA", "license": "AGPL-3.0-or-later", "copyright": "Copyright (c) 2026 FAKE Clinic",
 "pages": [{"text": "Last night", "items": [
   {"id": "night", "type": "date", "text": "Night", "required": true},
   {"id": "hours", "type": "decimal", "text": "Hours of sleep"},
   {"id": "wokeUp", "type": "boolean", "text": "Did you wake up?"},
   {"id": "quality", "type": "choice", "text": "How was the night?", "options": [{"code": "good", "display": "Good"}, {"code": "bad", "display": "Bad"}]},
   {"id": "naps", "type": "group", "text": "Naps", "max": 20, "items": [
     {"id": "napAt", "type": "string", "text": "At", "maxLength": 20}, {"id": "napMinutes", "type": "decimal", "text": "Minutes"}]}]}]}
```

```text
python3 scripts/native-forms/pack.py pack sleep-diary package/sleep-diary
java -cp … io.github.carlos_emr.carlos.form.engine.catalog.VerifyFormsMain check package/sleep-diary
```

This is a complete form: a page with all questions, a table for the naps, the usual buttons, drafts, history and export. Then add `behaviour.json` for rules, `reports.json` for paper, and `layout.json` last, when the generated page is not enough. `registration.json` gives the form names in other languages and its place in the lists. `src/test/resources/native-forms/samples/authoring/first-form` is a small form that has every ordinary wish of the next section; copy it.

`edition` says which published edition of the clinical form this is, for example `2020`. It stays the same in every release of that edition. A form of your own takes the year in which it was made. Optional `status` (`"draft"` or `"active"`, default `"draft"`) and `experimental` (`true` or `false`, default `true`) set the corresponding FHIR Questionnaire publication fields when a package is ready for clinical release.

## Ordinary wishes

| Wish | How |
|---|---|
| An answer that has to be there at every save | A dependency in `behaviour.json`: `{"items": ["pain"], "when": true, "effect": "require", "on": ["save"]}` |
| An answer that has to be there only when the form is completed | `"required": true` at the question. An ordinary Save keeps an unfinished form and does not ask for it |
| An answer that has to be there only under a condition | The dependency above with the condition in `when` |
| A rule that a completed form has to meet | A check with `"on": ["complete"]`. An ordinary Save leaves it open |
| Limits of a number | `controls.<id>.number` in `layout.json`: `{"min": 0, "max": 10, "fractionDigits": 1}`. The page and the server both refuse what breaks them, so no check is needed |
| A unit | Words after the field: `{"kind": "field", "item": "weight"}, " kg"`. On a generated page it belongs into the wording, `"text": "Weight (kg)"` |
| Something that is shown only for some answers | `when` at the element around it, and a dependency with the effect `show` for the question in it ([Layout](#layout)) |
| A total | A calculation, shown with the control `readout` |
| Table with rows that the clinician adds | A question group in `form.json`. A page without `items` shows it as a table with its buttons; in a page of your own use `repeat` and the commands `rowAdd` and `rowRemove` |
| A table on paper | In the `body` of a report sheet: a `table` with `thead` and, in `tbody`, a `repeat` over the group ([Paper](#paper)) |
| No buttons on paper | Nothing to do: neither the printed page nor a report has buttons. A button of your own that shall be printed needs a style ([Buttons on paper](#navigation-and-buttons)) |
| A button that prints the report | A command with the step `{"do": "print", "report": "diary"}`, and a button for it in `actions` of the layout. The standard button Print prints the screen |
| A second language | Leave `text` out of the questions, give every control a `label` with a key, and write `locale/<language>.json` for each language ([Words](#words-in-the-language-of-the-reader)) |
| Looking at the form | `node scripts/native-form-browser/server.js <authoring directory>` ([Author tools](#author-tools)) |

## Questions

`item[]` is one group per page (`page-1`, `page-2`, …). Its children are questions of type `boolean`, `string`, `text`, `date`, `decimal`, `choice`, or a **repeating group**: `type: group`, `repeats: true`, whose children are questions. Repeating groups do not nest. An information page is a `display` item. This repeating group is an addition to profile 1.0.0: every Questionnaire that was valid before is still valid and means the same. A clinician can add 50 rows. The standard extension `http://hl7.org/fhir/StructureDefinition/questionnaire-maxOccurs` with a `valueInteger` from 1 to 1000 on the group states another number (`"max"` in `form.json`). A record with more rows than that keeps all of them; they can be edited and removed, but none can be added. A row that was added is recorded also when it is empty, and counts and prints as a row.

* `required` is looked at only when the form is completed, in a group for every row. Everything else that has to be answered is a dependency with the effect `require`.
* `boolean` has three states: yes, no, not answered. A tick box that nobody touched is not answered, and unticking it gives back what was there before; only a recorded yes becomes no. Use the control `yesno` for a question that needs a clear yes or no. A second click on the chosen button, or Delete, takes that answer back, so it needs no extra button. A radio button of an original form that owns its own column is a boolean; `behaviour.choices` says which ones exclude each other. A radio group that owns one column is a `choice`; the layout places each option with `{"kind":"field","item":…,"option":code}`.
* `choice` options are `valueCoding` with system, code and display. The code is what is stored. `controls.<linkId>.choices` gives an option other words by its code, for example `{"phone": {"text": "byTelephone"}}`; an option without an entry shows its `display`. The page uses these words wherever it shows the answer, also for a screen reader, and so does a report sheet that repeats the page. Marks on a paper, exports, the history and the stored copy keep `display`, so that they read the same in every language. A chosen radio button of a `choice` cannot be taken back by clicking it again. Give the form a button with the step `clear`, an option for "not answered", or a `select` with `blank`.
* `text` is the name of the question in messages, on generated pages and on paper. A question without it is called by the `label` of its control, which can have a translation, and otherwise by its `linkId`. To write a wording once, leave `text` out, put the words into the locale files, give the control `"label": {"text": key}` and use the same key in the layout and in the reports. A `label` that contains a calculated value cannot be a name for the server, the history or the export, so such a question needs a `text` as well. In a message, in the history and on the added page of a report a reader has nothing but this name. So a tick box that is one option of `behaviour.choices` is named with its option, "Breakfast: none" and not "Breakfast": one name for two options that exclude each other is refused, in every language.
* The page and the server show the `message` of a check or a requirement as it stands, with the number of the row where it is about one. They put no name before it, so it has to say which question it means. In a list the sentence itself leads to the question.
* `number` of a control has rules and not hints. The page and the server refuse an answer that breaks one, at every save, and name the question; nothing is rounded. `min` and `max` are allowed values themselves, except `min` with `exclusiveMin`. `integerDigits` counts the digits before the point and `fractionDigits` those after it, without zeros at the end: 82.50 fits one digit, 82.55 does not. Do not repeat these rules in `checks`, because the clinician would get two messages. Without them a negative number is accepted, and a number that the column of a mapped form has no room for is refused only at the save.
* The sign for decimals is the point, on the screen, on paper and in what is stored. On a page in French, Spanish, Polish or Portuguese a `decimal` question also takes one comma, and shows it as a point. In English a comma is refused, because `1,000` is a thousand there. A text question keeps what is typed.
* `string`/`text` with `controls.<linkId>.date` or `.number` is an original free-text column that normally holds a date or number. Any stored text is kept and shown. In an expression such a question is a date or a number; `written` gives its text. Such a date is typed, shown and stored with `order` (default `year-first`) and the separator `/` (default) or `-`. A `date` question can be typed and shown in the same ways, with `-` as the default, and is always stored as `yyyy-MM-dd`. `accept` of a text is `date`, `partial` (also a year, or a year and a month) or `text` (anything). A year with its month always has the year first (`1998/06`, `1998-06`), whatever `order` says. For the last two `writes` is what the calendar enters instead of a full date. With `partial` that can be `yyyy`, `yyyy/MM` or `yyyy-MM`, because the control has to read it again; with `text` also for example `MMM yyyy`.
* A column for whole numbers, decimal numbers or dates needs a question of type `decimal` or `date`: it would refuse other typed text only at the save. The compiler sees this when the field states its `codec`. It does not know the live columns, so an author compares the others with the table.
* A tick box whose column holds text has the codec `flagText`: `yes` and `no` are the texts that are written. `readAsYes` lists further texts that are read as chosen, because another program or an import wrote them, for example `["on", "true", "1"]`. `ignoreCase` holds for all of them. A stored text that is none of these stays visible as it is and is not taken for a chosen or an empty box. An answer that nobody edits keeps its stored text.
* A date in a text column has the codec `dateText` and a `format`. A stored text in any other spelling is shown as it is and has no value. `"oneDigit": true` is for a question whose original page took a day or a month with one digit in the order of `format`: with `dd/MM/yyyy`, `1/6/2026` is then read as 2026-06-01, calculated with and printed in its box. The page shows the stored text beside the date, and it stays in the record until the question is edited. What is written has two digits. An impossible date and a year with two digits stay unread. The option needs the backend `mapped` and a question outside repeating groups.
* `maxLength` belongs to the question, not to its control, and counts characters. A TEXT column holds 65,535 bytes, and a character takes up to four of them: with a `maxLength` of 16383 every text fits. With a higher number a long text with accents can be refused at the save. `counter` only shows how much room the paper has.
* `"newline": "blank"` of a `textarea` makes the answer one line, for a column or a claim that cannot have a line break. Each line break (CR LF, LF or CR) becomes one blank, and nothing else changes: no blank is taken away. This holds for everything that is written, before its length is counted and before checks and calculations read it: what the clinician types or pastes, a prefilled answer, a result, a copy, and what a command or a draft gives. The box shows the lines while somebody types and the one line once it is left. A recorded answer that nobody edits keeps its line breaks.

## Layout

`layout.pages[i]` corresponds to `item[i]`. The id of a page is `layout.pages[i].id`: `navigation.initial`, the step `page` and `entries[].page` need it. `page-1`, `page-2` are only its names in the Questionnaire, in `record.page` of a mapped form and in the page data. Its tab shows `layout.pages[i].label`. Without a `layout.json` the pages have these names as their ids. A page without `items` in `form.json` has no questions; a page without `items` in `layout.json` is drawn by CARLOS from its questions.

In a page of your own every question is placed by exactly one `field` node (one per option for a `choice` shown as radio buttons). A `mirror` shows the same answer elsewhere, and edits it with `"editable": true`. `text`, `value`, `button`, `icon`, `image`, `repeat`, `each`, `plot` and `element` complete the vocabulary. `value` shows a value as it is, for a choice its code; a `mirror` shows the words of the option. `element` uses a closed tag, attribute and CSS property list. There is no HTML, script, URL or event handler text anywhere.

`controls.<linkId>` chooses the control of a question and its limits, words and size. `readout` shows an answer as plain text without a field, for a question that nobody types. `label` is the name for a screen reader; without it the `text` of the question is used.

**Shown for some answers only.** The effect `show` of a dependency hides the field, its message, and the `label` element whose `for` names the question. An element around them stays, so give it a `when` with the same condition. `when` alone changes only what is seen: it neither clears nor locks an answer. A recorded answer that is not shown is announced above the form.

An `image` with an empty `alt` is a decoration. Any other belongs to the content, and so does the background of a `plot`: when it cannot be loaded, the page says so in its place, in a notice and on its own paper, and draws no points of the plot. So write in `alt` what the picture is, not "image".

`layout.styles` is the form's own appearance. A selector is made of element names, class names, `[type=…]`, `:is() :not() :has() :first-child :last-child :nth-child() :checked :disabled :focus :hover`, and the combinators ` `, `>`, `+`, `~`. It is always applied inside the sheet, so it cannot reach the CARLOS page around it.

The properties that a style can set, on the screen and on paper: `accent-color`, `appearance`, `bottom`, `box-shadow`, `box-sizing`, `caption-side`, `clear`, `color`, `columns`, `cursor`, `direction`, `display`, `empty-cells`, `float`, `gap`, `height`, `hyphens`, `left`, `letter-spacing`, `line-height`, `max-height`, `max-width`, `min-height`, `min-width`, `object-fit`, `opacity`, `order`, `orphans`, `position`, `print-color-adjust`, `quotes`, `resize`, `right`, `row-gap`, `tab-size`, `table-layout`, `top`, `transform`, `transform-origin`, `unicode-bidi`, `vertical-align`, `visibility`, `white-space`, `widows`, `width`, `word-break`, `word-spacing`, `word-wrap`, `writing-mode`, `z-index`, `zoom`, and everything that is called `align…`, `background…`, `border…`, `break…`, `column…`, `flex…`, `font…`, `grid…`, `justify…`, `list-style…`, `margin…`, `outline…`, `overflow…`, `padding…`, `page-break…`, `place…` or `text…`. A size other than 0 needs its unit: a browser leaves out `"width": "10"` and says nothing, so the package is refused.

A style value can use the functions `rgb`, `rgba`, `hsl`, `hsla`, `calc`, `min`, `max`, `clamp`, `round`, `minmax`, `repeat`, `fit-content`, the linear and radial gradients, and `translate`, `scale`, `rotate`, `skew` and `matrix`. No other function is accepted, because several others load a file. The list is the pattern of `$defs.style` in the layout schema; the browser checks the same one. `position` can be `static`, `relative` or `absolute`. `display: none` and a `visibility` other than `visible` are only for `"media": "print"`: something that is not always shown needs `when`, so that a recorded answer is never hidden without a notice. For the same reason `opacity` and the arguments of `scale` cannot be zero, and neither can the width, height or font size of a `field` or `mirror`, whose `type` attribute belongs to the engine. `src/test/resources/native-forms/style-cases.json` has the shared cases.

`sheet.look` is `carlos` or `plain`. `carlos`, the default, draws controls, tables and tabs like the rest of CARLOS. `plain` starts from the browser's own defaults, for a form whose `styles` describe its complete appearance.

`patientLine` says where CARLOS shows its own line with the name, sex and age of the patient. Without the key it stands above the form on the screen and above every page that the browser prints, so that no sheet can end in the wrong chart. `"patientLine": "screen"` leaves it off the paper. Use it only for a printed page that goes to a third party, such as a letter, an invoice or an order, and only when that page names the patient itself. There is no other value.

### Words in the language of the reader

A text of the page is literal or `{"text": key}` with a key of the package locale files. That holds as well for the attributes `title`, `placeholder` and `aria-label`, for `blank` of a select, for the entries of `choices` and for the `label` of a suggestion; these five take no values to fill in. A key has to exist in the language of the package. Where the file of another language lacks it, the page shows the words of the package's language, and the [check](#author-tools) gives a hint.

* **Which language.** A window has the language of the signed-in user when the package has a locale file for it, otherwise the language of the package. That is the "form language" of these pages. An expression cannot ask for it.
* **Values in a sentence.** `{"text": "missing", "with": {"count": …}}` fills in `"missing": "{count} questions are not answered."` A missing value gives nothing. Every other brace and every apostrophe is printed as it is; there is no escape, so a literal `{word}` cannot be written.
* **Singular and plural** are two keys and two `text` nodes with opposite `when`.
* **A form in several languages** has no `text` at its questions but a `label` with a key at every control. The caption that a generated page gives a repeating group is its `text` in one language, so a table that needs two is written in `layout.json`.
* **One language only** have `pages[].text` and the `display` of an option in `form.json` (the tab shows `layout.pages[].label`, and `choices` gives the words of the options), the `text` of a question, and `entries[].label` in the lists of forms. `names` of `registration.json` gives the title of the form for each language, on the page and in the history.
* **A sentence that goes into an answer** is one text, whatever the language of the window: the value of an option of `choose` is stored as it stands, and an expression does not know the language. For standard sentences in two languages write two commands with one button each, so that the clinician chooses the language of the record and sees what is added.

### Navigation and buttons

`navigation` and `actions` are declarations. `style: custom` means that the page tree contains its own page buttons.

**The first page.** `navigation.initial` is an expression that gives the id of the page that opens first, for example the page of the current trimester. When it is absent, gives nothing, or names a page whose `when` is false, the form opens on the page that the address, the entry or the last save names (`record.page` in the page data, null when none of them names one), and else on the first page that is open.

**Short form.** A new form needs no design work: a page without `items` shows its questions in order with their wording and the default control of their type, repeating groups as tables with Add, Remove, Up and Down, and the standard action bar. The defaults are `yesno` for a boolean, `text`, `textarea`, `date`, `number` for their types, and `select` for a choice, or `radio` when the layout places its options one by one. The generated page has the classes `nf-question`, `nf-label`, `nf-options`, `nf-option`, `nf-rows`, `nf-row-actions` and `nf-row-add`, which a package cannot style: its own class names never meet them. A page is generated completely or not at all.

**The standard action bar** has Save, Save and exit, Print and Exit. Its Print prints the screen, also when the package has a report. A form with a report has its own `actions` with a button for a command that prints it.

**Buttons on paper.** A page that the browser prints leaves out its buttons, whatever their styles for the screen say. A style with `"media": "print"` that sets `display` shows one, such as `{"select": ".stamp", "media": "print", "set": {"display": "inline"}}`. A button with the `appearance` `link` or `plain` looks like the other words of the page and is printed with them.

## Paper

The button Print and the built-in command `print` print the pages as the browser shows them. A report of `reports.json` is a PDF that the server makes from the recorded answers. Its sheets have one of three contents:

* neither `marks` nor `body`, as in `"sheets": [{"id": "all"}]`: every question with its answer, one below the other. That is enough for a copy of the record. A tick box is printed there as its mark; one that nobody ticked is not listed, and the last line says so.
* `body`, a document sheet: a page tree like a page of the layout, printed with the recorded answers over as many pages as it needs.
* `marks` on a `background`: texts, ticks and lines at coordinates of an original paper.

```json
{"format": 1, "reports": {"diary": {"title": "Walking diary", "file": "walking-diary", "sheets": [{"id": "diary",
 "styles": [{"select": "th, td", "set": {"border": "1px solid #999999", "padding": "2px 6px"}}],
 "body": [
  {"kind": "element", "tag": "h1", "items": ["Walking diary"]},
  {"kind": "element", "tag": "p", "items": ["Weight: ", {"kind": "field", "item": "weight"}, " kg"]},
  {"kind": "element", "tag": "table", "items": [
   {"kind": "element", "tag": "thead", "items": [{"kind": "element", "tag": "tr", "items": [
    {"kind": "element", "tag": "th", "items": ["Day"]}, {"kind": "element", "tag": "th", "items": ["Minutes"]}]}]},
   {"kind": "element", "tag": "tbody", "items": [{"kind": "repeat", "group": "walks", "items": [{"kind": "element", "tag": "tr", "items": [
    {"kind": "element", "tag": "td", "items": [{"kind": "field", "item": "walkDay"}]},
    {"kind": "element", "tag": "td", "items": [{"kind": "field", "item": "walkMinutes"}]}]}]}]}]}]}]}}}
```

**How an answer looks in `body`.** `field` and `mirror` print the same: a tick box as an empty or a crossed square, without its wording, so write that beside it; `yesno` and radio buttons as one circle for each option with its word, the chosen one filled; a text, number, date or list as a framed box with the answer; a `textarea` as a larger box. No answer gives an empty box, an empty square or only empty circles. `value` prints the value itself, for a choice its code.

**The sheet.** A document sheet is printed on upright US Letter with margins of 10 mm, and another `size`, a `background` or a `foot` is refused; a sheet with `marks` can have any size.

* `thead` and `tfoot` are repeated on every page. A row stays on one page unless it is longer than about 25 lines; a longer one goes on behind the page, between two lines of text.
* A box or circle stays on one line with the word beside it. The rest of a long wording can continue on the next line.
* Tables are the safe way to put things side by side. An element with `display: inline-block` is never divided, so a high one moves to the next page as a whole, and it loses lines when it is higher than a page. Rules with `"media": "screen"` do not count on paper.
* A character that no font of CARLOS has is printed as �, and the foot line of that page explains it.

**Every answer has a place.** A recorded answer that no sheet shows is listed on an additional page, unless `unplaced` says otherwise. A report with several sheets can offer them as `selections`. An answer whose place is on another sheet of the report is not listed when only one selection is printed, and the paper does not mention it: so one report can have a sheet with and one without a telephone number.

**A value that a chart cannot draw is named.** A point outside of the axes, and a recorded text that is no number or date, like "12 lb" in this form, in a row or from another form, stand on the added page and under the chart of the screen. A point is left out without a word only when nothing is recorded for its `y`. The answers that `y` reads decide; without any of them the fields of operations do, also those behind a derived value. An operator that leaves missing values out, such as `first`, `concat` or `sum`, needs one of its values. Of `if` and `cases` only the result counts that the condition chooses: when it is empty, nothing is recorded, whatever another result has, and an answer that the condition reads does not count. The key of `map` and `bands` finds its result in the same way. The key itself is named when it finds no result, or one that reads nothing, such as a literal, and when it is recorded but cannot be used, like "12 lb" for a number. What the condition of `where` or `countRows` reads does not count either, and `each` over selected rows of a repeating group names only what these rows have. When a condition cannot be decided, because it has no value or compares something missing, or when the key is missing, and the expression then has no value either, the chart says that something is not usable and names no text. A literal and a fact of the patient have a value that nobody recorded: they hide no recorded text beside them, and alone they are nothing to name. Every other operator needs all of its values. Texts in rows of an operation that `y` itself goes through with `each` are not looked at: give every row its own point with `points.from` instead.

**A chart that lacks points says so.** When records are withheld from the reader, a reading has another unit or a list could not be read, the paper prints one sentence for each reason, never over the drawing, its numbers or another text. Without more words from you a sentence stands directly above the chart, in at most 28 points. Where a chart fills its art up to the numbers of the axis, name a free place in the plot:

```json
{"notices": {"x": 72, "y": 4, "width": 468, "height": 26, "minSize": 6}}
```

`x` and `y` are the upper left corner in points and are measured as `from` and `to` of the axes: from the left and the upper edge of the art, or of the paper without one. They do not follow `origin` and `unit` of the report. The box must lie on the paper and not on the chart; `minSize` is 6 if it is missing. The sentences stand one below the other and go around whatever else is printed there, and a sentence of several charts with the same box is printed once. What has no room goes to the added page, and "See (a)" stands in its place or, if even that has none, at the nearest free place. Print the sheet once with every conditional line and every sentence.

What the page asks before it prints answers that are not saved, and the marks on such a paper, are in [Paper](runtime.md#paper) of the runtime.

## Commands

Built in: `save`, `saveExit`, `exit`, `print` (browser print), `nextPage`, `previousPage`, `refreshChart`, `help` (name, edition and release of the form), `page` with argument `page`, and `rowAdd`, `rowRemove`, `rowUp`, `rowDown` with argument `group`; the last three belong inside the `repeat` of that group. A package cannot redefine them. Others are written in `behaviour.commands` as a list of steps. `with` passes arguments, so one command can serve many cells:

```json
{"commands": {"pick": {"arguments": {"target": "item"}, "steps": [
   {"do": "choose", "options": ["+ve", "-ve", "N/A"], "as": "picked"},
   {"do": "assign", "assign": [{"item": {"var": "target"}, "value": {"var": "picked"}}]}]}}}
```
```json
{"kind": "field", "item": "proteinWeek12", "commands": {"doubleClick": {"name": "pick", "with": {"target": "proteinWeek12"}}}}
```

**Built-in commands take the same arguments:** `{"name": "rowAdd", "with": {"group": "walks"}}`, `{"name": "page", "with": {"page": "walks"}}`.

**Ways to save.** `save` and `saveExit` are the submissions of CARLOS. `lifecycle.submissions` adds others, for example `{"sign": {"complete": true, "then": "exit", "readOnlyAfter": true}}`. A submission is not a command: a button reaches it with a command that has the step `{"do": "submit", "submission": "sign"}`.

* `complete` says whether this save completes the form. Without it `completeOn` decides, whose default is `["saveExit"]`. Every revision is complete or not by its own submission, so an ordinary Save of a completed record makes it incomplete again.
* `then` is `stay` (the form remains open) or `exit` (it closes). `continue` is another word for `stay`. The next steps of the command are carried out after a save that succeeded, and not after one that was refused.
* `readOnlyAfter`: the record cannot be edited after this save.

`lifecycle.autosave.mode` is `draft` (private until somebody saves), `revision` or `off`. A package that says nothing about it has `draft`: when a session ends, what was typed is still there. The page always gets the mode that applies. With `off` everything since the last save is lost with the session. A timed revision is a submission `save`, so `completeOn` cannot list `save` with it, and neither can the package say `readOnlyAfterSave`: the clock cannot know that a form is complete, or that nobody will change it again. `draft` goes with both.

`lifecycle.confirmSave` holds the question for each submission that asks before it saves, such as `{"save": "Save this form?", "saveExit": {"text": "saveAndClose"}}`. A submission without an entry saves at once. Timed saves never ask, and neither does the save that a step carries out by itself, such as `"save": "changed"` before a print. A save that the user chooses in the [question before a print](runtime.md#paper) asks like the button Save.

`behaviour.events` starts a command on `open`, `change`, `click`, `doubleClick`, `focus`, `leave` or `key` of the listed questions. Its arguments can use `{"var": "item"}`, the question at which the event happened. `change` follows only what somebody enters in a field: an answer that a command, a calculation or a copy sets starts no event. A key that starts something for which the server is needed, such as a save, ends the entry in its text box first: the commands of `change` and `leave` run before it, as before a button, and do not run again when the clinician leaves the box without another entry.

A command of `open` runs once, at the opening. When an operation of the opening gives its rows later, the commands of `open` that use its result run again from their first step, and no others: after "Try again", and after the save that turns a new record into a saved one, for the operations whose `when` has become true with it. So a command that waits for a result does nothing else. A save that ends the work reads nothing. The page waits with it while a question that such a command changes has an answer that is not saved, so that nothing the clinician entered is replaced.

**When a check and a requirement are looked at.** `on` names the moments; without it that is `save`. Every submission is the moment `save`, Save and exit included, and one that completes the form is the moments `save` and `complete` together. So `"on": ["save"]` holds for completing too, and `"on": ["complete"]` is what an ordinary Save may leave open. A check with both runs once.

`scope` says which answers a check is about. `edited` leaves old answers alone: the check runs only when one of its `items` was changed since the window was opened, so name in `items` every question that `valid` reads. `always` looks whatever was changed. Without the key a check is `always` when it has no `items`, and when `on` has `complete` but not `save`, because a form is often saved today and completed tomorrow; every other check is `edited`. When all `items` belong to one repeating group, the check is made for each row, `item` reads the answer of that row, and the message has its number.

`leavePage` is the moment before any other page opens. `nextPage` is only the command of that name, which is also the Next button of the navigation: going back, a tab and a command with a `page` step do not ask, as on the original pages. Both look at the questions of the page that is left, and only the browser does so: the server checks `save`, `complete` and `print`. An `error` check that looks at a question before Next also stops at an entry that cannot be read. A `confirm` or `warning` check of the package speaks at every Next and at every save, as often as it applies. Only two notices of the engine itself, about a name that was shortened and about a chart that could not be read, are shown once for the same answers.

A check with `change` in `on` runs when the clinician has finished with one of its questions, and when one of them has got a new result. What it finds stands beside that question. Only a check with the severity `error` looks like an error there. At a save `error` refuses, `confirm` asks, and `warning` informs in a dialog that has to be closed before the save goes on.

**Rules that clear.** A dependency with `"otherwise": "clear"` takes an answer away when its condition ends. The condition must not follow from the answers that it clears, neither at once nor through a calculation, a copy or another such rule: the answer would go and come back without end. Two answers that clear each other are refused for the same reason; for yes or no questions there is `choices`. What the form fills in by itself cannot be cleared either, because it would be filled in again: a condition of a calculated answer belongs into the calculation, `{"if": [condition, value, null]}`, and that of a copy into its `when`. A calculation with `"mode": "command"` can be cleared. Answers with the relation `mirror` are one answer in several places, so a rule that clears one of them has to clear all of them, and none of them can be calculated or copied as well: calculate one question and copy it into the others.

**When an operation is loaded.** `when` of an operation belongs to `"load": "open"`: it is asked at the opening, and again after the save that turns a new record into a saved one. With `"load": "demand"` a command decides, so the condition is the `when` of its step.

**Answers that a command sets.** A command can also fill a question with `readOnly`; that is the usual way to let a button and nothing else decide an answer. The server then takes any text for this question, because it cannot see which command sent it. A locked calculation cannot be a target.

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

A command can change answers of every page, also of one that is not open. Nobody sees such a change, so let the command open that page with a step `page`, or say it with `alert`.

When a command fills questions that nobody can type from a row that was chosen, for example the address of a letterhead, assign all of them in one step without `when`, `ifEmpty` and `confirmReplace`, and let nothing else change them. The server then compares them with the rows that it has read itself and refuses every other value.

**Printing a part.** `selection` of a step `print` names one of the `selections` of the report. With `"pages": "choose"` the user ticks them instead:

```json
{"do": "print", "report": "record", "pages": "choose", "save": "changed"}
```

The window lists every selection whose `when` is true. The one that has the id of the page on the screen is ticked at first; if none has it, all are. Without a tick nothing can be printed. The paper has the sheets of all ticked selections, each once and in the order of the report. The compiler refuses `choose` for a report with fewer than two selections. The other values of `pages` are for a print without a `report`, which prints the screen.

`save` says what the step does with answers that are not saved: `changed` saves them first, `always` saves in every case, `never` saves nothing by itself. What the page asks before it prints an answer that is not saved, and what stands on such a paper, is in [Paper](runtime.md#paper).

With `confirmReplace`, which is a question for the clinician, `assign` asks once before it replaces other answers, also those in another box of an exclusive choice. The page adds their number and names. An answer that equals the constant with which `prefill` begins every new record, such as "not discussed", does not count, in a saved record either. After "No", or when one of the questions is locked, the step changes nothing and the command ends.

A step whose `when` is false is skipped. Cancelling `confirm`, `choose`, `ask`, `enter` or a choice of pages ends the command without a change. All assignments of one step are calculated first and then applied together as one edit. Everything a command assigns is an ordinary edit by the clinician: it marks the form as changed, runs automatic calculations and is checked by the server. `assign` without `confirmReplace` and `calculate` leave a question alone that a rule locks, and the page names it.

## Copies

`behaviour.copies` lets a question follow another one, always or while `when` is true, for example a postal address that is the same as the home address. The question is locked while it follows. **If several copies to one question are active, the first one in the file decides**, on the screen and on the server. While the condition of a copy reads a stored answer that nobody can read, neither it nor a later one copies anything. A question with an unconditional copy or a calculation has no further copy.

A copy moves the exact text, and nobody can correct the locked question. So the compiler requires that both questions have the same type and, for dates, the same `order` and separator; that the target accepts every text that the source accepts; and that a choice has an option for each answer of the source. A text with a `date` or `number` control counts as a date or a number here, so it can only be copied into a question with the same control, and not into plain text. A calculation converts between notations; a copy does not.

## What a missing key means

| Key | Without it |
|---|---|
| `when` of a node, page, step, prefill, copy, effect or operation | Always. A `when` whose value is missing counts as false |
| `prefill.record`, `prefill.overflow` | `always`: saved with the first revision. `refuse`: a longer value is shown and has to be shortened |
| `chartRefresh.mode` | `offer` |
| `operations.load` | `open` |
| `calculations.mode`, `override`, `missing` | `automatic`, `locked`, `clear` |
| `choices.relation`, `choices.required` | `exclusive`, false |
| `dependencies.otherwise`, `dependencies.on` | `keep`: the answer stays. `["save"]` |
| `checks.severity`, `checks.on` | `error`, `["save"]` |
| `checks.scope` | `always` for a check without `items`, or with `complete` and without `save` in `on`; otherwise `edited` |
| `lifecycle.completeOn` | `["saveExit"]` |
| `submissions.<name>.then`, `readOnlyAfter` | `stay`, and what `readOnlyAfterSave` says (false) |
| `lifecycle.autosave` | `draft`, every 60 seconds |
| `lifecycle.saveWhen` | `changed`: nothing is saved without a change. A new record can always be saved |
| `navigation.style`, `show`, `placement`, `saveOnLeave` | `tabs` for more than one page, otherwise `none`. `one`, or `all` when the style is `none`. `top`. `never` |
| `actions`, `actions.placement` | The standard action bar, `bottom` |
| `sheet.look`, `sheet.print.pages` | `carlos`, `all` |
| `date.order`, `date.separator`, `date.accept` | `year-first`; `-` for a `date` and `/` for a text; `date` |
| `number.signed`, `exclusiveMin` | true, false. Without `min` and `max` every number is accepted |
| `group.max` in `form.json` | 50 rows |
| `mirror.editable` | false |
| `ask.type` | `text` |
| `reports.shows`, `unplaced.print`, `overflow` of a mark | `saved`, `list`, `continue` |
| `styles.media` | `all` |
| `registration.capture`, `menu.offerNew`, `menu.order`, `right` | `snapshot`, true, 0, `_form` |
| `aliases.paths[].patient`, `record` | `demographic_no`, `formId` |
| `storage.backend` | `generic`. An explicit `mapped` or `continued` describes historical compatibility. [Site activation](runtime.md#site-writer-selection) chooses the writer. |
| `storage.fields.<id>.codec` | What fits the type of the question and of the column |
| `unset`, `cleared` in a column of the record | NULL for an answer that nobody gave, or an empty text where the column cannot be NULL. A text that was emptied is an empty text, everything else NULL. A number, date, yes or no in a column that cannot be NULL has no value for "not answered": there the package has to state both. `"zero"` can be stated for a yes or no question only |
| `unset`, `cleared` in a child relation | `absent`: no row. `remove`: the row goes away |
| `record.author.set`, `record.edited.set`, `record.created.set` | `revision`, `revision`, `create` |

## Safety rules that no package can change

1. Opening, printing, exporting or refusing a record never writes. Exporting loads the saved record through a dedicated read-only path without opening a session editor or running open-time operations.
2. Prefill and defaults apply to a new record. A stored record is shown as stored: no recalculation, no recoding, no default.
3. The browser sends only what the clinician changed. The server applies that patch to the revision it locked, so an untouched answer, an unknown code, an unusual flag and a column without a question are copied byte for byte. Only what the package itself hands to the engine is written again: the positions of the rows of a changed list, `columns`, author and edit time.
4. A stored value that the current definition cannot represent is displayed as stored, marked, and kept until the clinician edits exactly that question.
5. A calculation runs only when the value of one of its inputs really changed. A stored total without its answers is accepted and kept. A locked calculation is recomputed by the server. A submitted result that differs is refused, except the recorded one, in whose place the server stores its own.
6. A recorded answer that a condition has hidden, a region has collapsed or a report has no place for is announced, never silently dropped.
7. Identity copied into a record stays as it was recorded. `live` and `chartRefresh` declare anything else.
8. A failed print, export or lookup is never reported as a failed save, and a failed read is never shown as "no records".
9. Messages name the question and the rule in the form language, never only "invalid request".
10. A package can only restrict access, except that `right` can name `_billing` for a form that belongs to billing (see below). It cannot grant a privilege, name a table, run SQL, call an address or load code.

## Registration

`entries[0]` is the form. More entries are presets of it: they share its history and differ in `parameters`. `offerNew` and `order` are defaults that the site's Select Forms screen overrides. `provinces` decides what is offered where the clinic has no row of its own in its list of forms; with a row, the row decides in every province. `label` has one language: the lists of forms show it to every user, or the name that the site gives the form in Select Forms. `aliases.names`, `classes` and `paths` are the original identities. They are matched exactly, must be unique across the installed generation, and select a definition; they never select a file. An address alias states which request parameter carries the patient and the record if they are not `demographic_no` and `formId`.

**Printing a captured chart.** In `registration.json`, choose the saved report and optionally one of its named selections.

```json
{"chartExport": {"report": "visit", "selection": "summary"}}
```

The selection in `reports.json` lists the sheet IDs. Sheets print in report order with their conditions and continuation rules.
Omit `selection` to use the report's `defaultSelection`, or all sheets if it has none. The packer and compiler check
both names against this presentation. The chart uses only captured answers. A report that requires a live operation
can refuse the print. This leaves the complete data summary and the reason in Reports.

Without `chartExport`, one report supplies the default print. Several reports require an explicit choice for the chart.
With no report the engine lists all questions in Questionnaire order, including unanswered questions and unticked boxes.
Give each question meaningful text and supply display text for choices. A broken layout never triggers the answer list.
The optional `attachable` setting still controls the separate, site-wide attachment feature. Any number of forms can declare
`chartExport`. Install a reader supporting this key before installing packages that use it.

**The right of a form.** A form is opened with `_form` and `_demographic`: read to see, print and export a record, write to save one, both for the patient. `"right": "_billing"` in `registration.json` puts `_billing` in the place of `_form`, for a form that was always part of billing. It holds for everything of this form: opening, saving, drafts, paper, export, its pictures and its rows in every list and count. So a user who has only `_billing` sees the records of such forms and no others. In a CDS chart export the printed copy also requires the chart form right `_form`, even if the package requires `_billing`. An operation or a link that reaches into other forms or another part of the chart keeps its own right; one that only serves the open form, such as a code search, asks for the right of that form ([operations.md](operations.md) says which). `access` can add limits to either right. All presentations of a package have the same right, and a record whose package is no longer installed keeps the opening right and access restrictions recorded when that release saved it (failing closed if the stored policy cannot be read).

**Addresses and names need a grant.** The compiler cannot know whether an address belongs to a page that CARLOS itself still serves. So the site's [`policy.json`](runtime.md#installed-generation) lists in `addresses` every `aliases.paths[].path` and in `names` every entry of `aliases.names` and `aliases.classes`, like the `operations`, `settings` and `sources`. Without a grant the package is `NOT_APPROVED` and the message names what is missing.

**Words of old records.** A record keeps the words under which it began. `presentations` names an alternate for the origins of the first revision, and the first entry that fits is used: `carlos` is a record that the engine began, `oscar19` a verified import from OSCAR 19, `unknown` a record of the earlier program, for which nobody noted where it was written, or a verified import from an earlier CARLOS. These three are all that the engine can tell apart. A later revision has the origin of the record that it continues, also when its answers were edited, so an edit never puts the words of today over an answer to the old ones. A new record always gets the primary presentation. `when` narrows the choice and can read only what stays the same as long as the record exists: a question that nobody can edit and nothing calculates, `origin`, `created` and `savedBefore`. A single sentence that changed needs no alternate: [`savedBefore`](expressions.md) chooses it.

`history.sources` can only name a source that the storage of the package or of one of its alternates reads. The chart would list records of any other source, and none of them could be opened. An alternate whose storage does not fit the database of the site leaves the form available, and the administration report names the form, the alternate and the fault. A record that needs the alternate is refused when its answers cannot be read. When they can be read and only a new version cannot be saved, it opens read-only from the start and says so; its history and its paper work as before. The same happens when the site inventory does not have `"write": "append"` for the mapped source of an alternate. That is a decision of the site, so the report mentions it without asking for attention.

A launch parameter is `text`, `integer`, `boolean` or `date`; the value in an entry has to fit its type. It always comes from the address, and is only as trustworthy as that.

## A second release

Keep `id` and `edition` and increment `release` for a compatible correction. Preserve the original package and its assets. Use a new question identifier when the meaning changes and a distinct canonical for incompatible definitions. The new release takes new records. By default a saved record opens and prints with its writing release. Installing an update never rewrites a response.

* For a print defect, an operator can specify `--print-correction OLD_MANIFEST_SHA256` while installing one compatible release. A separate corrected copy uses the stored answers and approved replacement report. Ordinary printing and the response retain the captured release. See [runtime](runtime.md) for compatibility checks.
* For a compatible editor change, `--opens OLD_MANIFEST_SHA256` selects another presenter. Retain old question meanings, types, options, units, columns and storage bindings. A clinician must explicitly confirm a cross-release save. Timed saves cannot migrate a record. Editing the proposal requires fresh confirmation. The review is recorded with the new revision. Existing responses export against their own Questionnaire even when an editor uses a replacement.
* An editable record opened under another release offers differences for visible, locked, automatic decimal scores with complete direct inputs from the saved answers. It shows the earlier and proposed values. A suggestion needs acceptance. Missing, unreadable, dependent or live inputs require manual review. Do not use this for speculative reconstruction or bulk recalculation. A completed engine response with changed answers compared with its previous completion exports as `amended`. Drafts remain `in-progress`. No amendment is inferred for a source with unknown completion.
* Rows from earlier programs can lack a known writing release. Keep that uncertainty explicit. `{"record":"savedBefore","release":"1.1.0"}` can choose earlier wording in the layout. A form whose old records need other pages can use an alternate ([Registration](#registration)).

## Later versions of CARLOS

**From the first CARLOS release that contains this engine, every later engine of the specification v1 opens every installed package that the engine of an earlier CARLOS release accepted.** A saved record opens with the release that wrote it, so an update that refused this release would close the records of its patients.

* A new rule can refuse a package when it is packed or checked (`pack.py`, `VerifyFormsMain check`) or installed for the first time. For a package that is installed already, the same fault is a hint.
* What an accepted package uses stays: its keys, operators, facts, the version of each operation, and the [limits](#limits), which can only grow.
* A change that cannot keep this needs a new version of the specification.

**Packages made before that first release have no such promise.** An engine of that time can refuse a package that the engine of the day before accepted. The records of such a release are kept, and they open again when a corrected release of the form is installed that names the refused one under `opens`.

A test that keeps this promise comes with the first released packages: they are added to the tests, byte for byte, and every later engine has to compile each of them as an installed one.

## Compilation

The compiler refuses a package before it is served, with the file, JSON pointer and rule that failed and no clinical content. It reports every problem that it can find in one run. A file that breaks its schema, and a question or a derived value with a fault, hold back what is built on them, so check again after a correction. Besides the schemas it checks: digests and the complete file list; one owner per answer; every reference (question, command, operation, message, asset, page, plot, report); expression types; argument types at each use of a command; dependency cycles among calculations, derived values and copies; that the operations and the site and user settings in use equal `requires.operations` and `requires.settings`; that every question has a storage field, or none does for the generic backend; that a prefilled text with a `maxLength` says with `overflow` what happens to a longer value when the clinician cannot edit it; that every question is printed, listed as `unplaced`, or the report is a document sheet that contains it; bounded work.

A locale file cannot use a name below `form.engine.`: those messages belong to CARLOS.

**It does not judge sense.** It refuses limits that nothing can meet and codes that are no option, but whether a check can ever be true, whether a formula is right and whether a sentence fits its question has to be tried with answers.

**Hints** do not refuse a package. They name words that the file of another language lacks, a `{value}` that a sentence does not use in one of the languages, a key that nothing uses, a command, an operation or a link that nothing uses, a question without any name, and questions that have one name together.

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

A result of a calculation with `"mode": "command"` stays as it is when an answer or a chart value behind it changes, such as an age after a corrected date of birth, and the page does not mark it: as on the original pages, the clinician presses the button again. So such a calculation needs `"override": "allowed"`, and the compiler refuses it without. A locked result has to be what its answers give at the save, and nobody can promise that of one that only a button calculates.

## Author tools

The toolkit needs Python 3.10 or later and the standard library. Run the first command once in CARLOS. Distribute the resulting toolkit separately from any clinic packages. Extract it, then run the remaining Python commands from the toolkit directory.

```sh
python3 scripts/native-forms/pack.py toolkit /tmp/native-form-toolkit.zip
python3 scripts/native-forms/pack.py pack "$SOURCE" "$OUT/my-form.zip"
python3 scripts/native-forms/pack.py check "$OUT/my-form.zip"
python3 scripts/native-forms/pack.py unpack "$OUT/my-form.zip" "$OUT/rebuilt-source"
carlos-ctl forms install --dry-run "$OUT/my-form.zip"
```

`pack` can also write a directory. `check` accepts ZIPs, unpacked packages and authoring directories. It checks file lists, digests, schemas and local image, help, link and report assets, including alternatives. The application compiler checks the full Questionnaire, types, bindings and clinical rules. An alternate inherits every file it does not replace.

`java … io.github.carlos_emr.carlos.form.engine.catalog.VerifyFormsMain check <package directory>…` applies the complete compiler to packages that are not installed, also to one that was changed by hand. Its messages name the file and the place in the authoring directory, for example `layout.json#/controls/pain/number/min`; `--json` has that place under `source` and the place in the package beside it. `verify <generation directory>` applies it to a whole generation with its grants and conflicts. It also compares each package with the inventory: the roles of the relations, their identifier, owner and patient columns, their fixed columns and the write mode. Neither command knows the columns of a clinic. A misspelt column of an existing relation is only found where that relation exists, so open a form over existing relations once on a database that has them, before it goes to a clinic. The exit code is 0 without a problem, also with hints, 1 with a problem, 2 when nothing could be checked.

`node scripts/native-form-browser/server.js <authoring directory>` shows the form in a browser, with the scripts and styles of CARLOS and a FAKE patient. Nothing is kept, checks of the server are not made, operations give nothing, and a report is a stand-in: the paper and the scenarios of a form are tried in a test installation.

There are no shared lists and no includes. A long table, or two sheets that repeat each other, is best written with a script that prints the JSON.

### Outside formats

An optional `exports.json` describes flat XML documents. Only install packages using this companion
on a reader supporting it. The authoring directory, package checksums and verification include it as
they do the other companions. The format name is local to a package.

```json
{"format":1,"exports":{"visit-summary":{
  "title":"Visit summary","type":"xml","element":"visit","records":"latestOfEach",
  "fields":[
    {"name":"DOB","patient":"birthDate"},
    {"name":"ONSET","answer":"onset","date":"iso"},
    {"name":"DISTANCE","answer":"distance","number":"whole"},
    {"name":"MODE","firstTicked":[{"answer":"walking","code":"W"},{"answer":"running","code":"R"}]},
    {"name":"DETAILS","answer":"details"}
  ]
}}}
```

The writer emits UTF-8 XML in field order. Use `namespace` for a default XML namespace.
`latestOfEach` includes the current record of each history and `all` includes earlier records too.
When the recipient requires every element, put `"allFieldsRequired":true` beside `records`.
The default is false. With this flag, an absent element, including an unused numbered
slot, makes the XML incomplete. An emitted empty string counts as present.

The approved reader for each saved record supplies its XML rules. The selected and saved
formats must match in title, root element, namespace, record selection and ordered field
rules. A difference in `allFieldsRequired` alone is compatible. If either release requires
all elements, the stricter check applies. This flag never changes the XML values.

An `answer` copies a scalar response. ISO dates require a date question and rounding to a whole
number (nearest, ties away from zero) requires a decimal. For older measurements stored as
a short string, declare `"number":"wholeText"`. The saved text must parse as a decimal.
An outside format may also declare the following constrained rules at field level.

- `"date":"isoUtc"` emits the saved calendar date with a `Z` suffix, independent of the
  host time zone. It never shifts the day. Use `"date":"iso"` for dates without a zone.
- `"scale":{"factor":1000,"below":100}` modifies a number conversion. Use only when the
  input and destination units are known. The source must be a positive plain decimal strictly
  below the limit, with up to twelve digits on each side of the point. Multiply before rounding.
  Other inputs, including unit suffixes and ambiguous magnitudes, stay in reconciliation.
- `"omitCode":"unset"` with a scalar choice answer leaves that declared option out of the
  XML. The code must match a declared choice of 1 to 255 characters. The answer remains in reconciliation.
- `"textLines":["note","previousNote"]` writes the recorded text in order, separated by LF.
  Use this for a required string that may be empty. Without any recorded text this emits
  an empty element, which counts as present even with `allFieldsRequired`. Use a single
  `answer` instead when an unanswered question should leave the element absent.
- `"answer":"stops","integerList":{"following":["second","third"],"minimum":1,"maximum":20}`
  emits the first item under the field name, then fills the named slots in order. Supply
  distinct, in-range unsigned integers without leading zeros, separated by whitespace,
  commas or semicolons. Only supplied items are written. Reject the entire list to
  reconciliation on malformed input, duplicates, extra items or over 1,024 trimmed characters.
  At most 32 slots are allowed, including the field itself. Names must be unique in the document.
- The first marked boolean wins in array order. Additional marks stay in reconciliation.
  If a saved response contradicts a package’s exclusive choice or has an unrepresentable
  tick, the group produces no element, even if it has a default. An unanswered group emits no element unless
  it declares `ifUnticked`, the receiving format’s explicit default code. When no question
  exists for a destination, `"unassessed":"U"` may supply only the receiving format’s
  explicit unassessed code. It cannot be combined with an answer or other source.

The receiving format may require elements for which the record has no value. Installation
checks these rules and their sources. It cannot certify conformance to an external schema.
Validate synthetic output against that schema before releasing a package for clinical use.

The only patient facts are `name`, `birthDate`, `birthMonth` (YYYY-MM),
`healthNumber`, `sex` and `postalPrefix` (first three characters). The standalone export reads
these from the authorized chart at export time. An absent name or incomplete date supplies
no value for that element. Years outside 1000–9999 count as missing, as on the chart.
A known year and month can supply `birthMonth` without a day.
An invalid calendar date refuses the record. A patient field may declare a `codes` object
mapping exact source strings to output codes. Unrecognized values refuse the record. No scripting, templates or external references
are supported. The compiler rejects unknown questions, repeating answers, duplicate destinations
and incompatible conversions. The reconciliation list identifies recorded answers with no
destination, including additional ticks, repeating answers and retained columns. Keep the complete
record alongside lossy formats.

#### Saved form XML

The standalone `POST /form/exportForms` accepts `choice=<id>/fhir-xml` for
all eligible saved revisions. Each `record-N.fhir.xml` is the XML serialization
of the same R4 QuestionnaireResponse as `<id>/fhir`. It uses the same reader,
release, patient checks, question identifiers and extensions. It requires no
`exports.json` and does not apply options reserved for outside formats.
Both serializations preserve historical text that XML 1.0 cannot represent
in a `valueBase64Binary` extension. Decode its bytes as UTF-8. The same rule
applies to whitespace-only text and retained values without a question.

Chart exports also provide original storage fields when no question mapping
exists. In the first summary PDF of an eligible revision, `saved-form.xml` is
UTF-8 with root `savedForm` in namespace `urn:carlos-emr:saved-form:1`. The
attributes `revision`, `revisions`, `part` and `parts` use summary numbering.
The complete reassembled record has zero for both part attributes. The root
`table` and `id` identify the stored record. Each `row` contains its `table`
and ordered `field` children with a `name` and one of the following values.

- `text` preserves the stored string, including an empty string.
- `null` indicates a database null. `withheld` keeps protected values out of the file.
- `binary` records `bytes` and `sha256`, plus `decodedText` when the registry
  declares a text encoding. Consult the summary for separate images.

For any text marked `encoding="base64-utf16be"`, decode Base64 and read the
original UTF-16 code units in big-endian order without a byte order mark.
This preserves carriage returns, forbidden XML characters and unpaired surrogates.
The file makes no clinical interpretation. Use the package format for a receiver
that requires a specific external schema.

#### XML review reasons

The standalone exporter uses the approved package for each eligible record.
There is no form-specific XML action or built-in mapping to fall back to. Publish
and approve the package, verify the receiving system and retain compatible releases
for history. Chart printing and data summaries are independent of this XML choice.

`POST /form/exportForms` withholds incomplete XML by default. The optional
parameter `includeIncompleteXml=yes` (**Include incomplete XML for review**) includes
those documents unchanged as `incomplete/record-N.xml`. Omit the parameter to withhold
them. Repeated or unexpected values return HTTP 400. Documents with no missing required
elements remain at `record-N.xml`. This option leaves PDF, FHIR, access checks and
record refusals unchanged. The writer does not validate an external XSD.

For XML, the independent option `includeSourceFhir=yes` (**Include saved form as FHIR R4**)
adds `source/record-N.fhir.json` for each eligible revision, even when incomplete XML
is withheld. It defaults to off. The R4 `QuestionnaireResponse` uses the same saved
record without additional demographic lookups. It can disclose identifying references,
the author and answers outside the XML mapping. Match question identifiers to `linkId`
and inspect `stored-value` extensions for values without typed answers. The response
uses `undisplayed-value` for retained data without a question. A refused record
supplies no source file. A FHIR encoding failure leaves XML handling unchanged.

The ZIP numbers eligible records in review order, including withheld records. For
either choice, `record-N-missing.txt` lists missing required elements in declaration
order and `record-N-omitted.txt` lists identifiers of saved answers the format could
not carry. A rejected answer and its destination can appear in the respective lists.
Each nonempty list goes in the ZIP root. See the [operator guide](../../cds-export-operator-guide.md#export-a-form-separately)
for the counts in `result.txt`.

When required elements are missing or the format supplies explicit `unassessed`
defaults, `record-N-review.txt` in the ZIP root groups destinations by reason.
It names source question or patient fact identifiers where applicable and includes
no saved values. The check covers the authorized revision and declared patient
facts only. It cannot establish whether information exists elsewhere in the system.

| Reason | Meaning |
|---|---|
| `NOT_RECORDED` | The saved revision has no recorded answer for this source. |
| `PATIENT_FACT_UNAVAILABLE` | The requested demographic fact was unavailable or incomplete at export time. |
| `UNREADABLE` | The reader could not recover the stored answer. |
| `UNSET_CODE` | The saved choice matches the format's explicit `omitCode`. |
| `RECORDED_NOT_USABLE` | The format cannot safely represent the recorded value. |
| `NO_SELECTION` | No selected option supplied a code for this element. |
| `CONFLICTING_SELECTION` | Conflicting selections prevent a reliable code. |
| `LIST_TOO_SHORT` | A valid list supplied fewer items than the required slots. |
| `LIST_NOT_USABLE` | The recorded list failed the format's rules. The writer omits every slot. |
| `NO_SOURCE_QUESTION` | The package supplies an explicit `unassessed` default for a destination without a question. The element counts as present. |
