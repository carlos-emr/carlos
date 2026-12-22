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

Every file must be listed in the manifest, and every listed file must be used. Working files of an author (`authoring/`, review notes, inventories) stay in the source repository and are not installed. Files are UTF-8 strict JSON: duplicate keys, trailing text, comments and non-finite numbers are refused. Limits: 64 MiB per package, 16 MiB per file, 10,000 questions, 64 pages, 100,000 layout nodes, depth 60, 20,000 nodes per expression file.

Three version numbers are independent: the specification (`1.0.0`), the clinical release of the form (`Questionnaire.version` = `manifest.release`) and the manifest digest that identifies exact bytes.

### Questions

`item[]` is one group per page (`page-1`, `page-2`, …). Its children are questions of type `boolean`, `string`, `text`, `date`, `decimal`, `choice`, or a **repeating group**: `type: group`, `repeats: true`, whose children are questions. Repeating groups do not nest. An information page is a `display` item. This repeating group is an addition to profile 1.0.0: every Questionnaire that was valid before is still valid and means the same.

* `boolean` has three states: yes, no, not answered. A radio button of an original form that owns its own column is a boolean; `behaviour.choices` says which ones exclude each other. A radio group that owns one column is a `choice`; the layout places each option with `{"kind":"field","item":…,"option":code}`.
* `choice` options are `valueCoding` with system, code and display. The code is what is stored.
* `string`/`text` with `controls.<linkId>.date` or `.number` is an original free-text column that normally holds a date or number. Any stored text is kept and shown.

### Layout

`layout.pages[i]` corresponds to `item[i]`. Every question is placed by exactly one `field` node (one per option for a `choice` shown as radio buttons), on its own page. A `mirror` shows or edits the same answer elsewhere. `text`, `value`, `button`, `icon`, `image`, `repeat`, `each`, `plot` and `element` complete the vocabulary. `element` uses a closed tag, attribute and CSS property list. There is no HTML, script, URL or event handler text anywhere.

`layout.styles` is the form's own appearance. A selector is made of element names, class names, `[type=…]`, `:is() :not() :has() :first-child :last-child :nth-child() :checked :disabled :focus :hover`, and the combinators ` `, `>`, `+`, `~`. It is always applied inside the sheet, so it cannot reach the CARLOS page around it.

`sheet.look` is `carlos` or `plain`. `carlos`, the default, draws controls, tables and tabs like the rest of CARLOS. `plain` starts from the browser's own defaults, for a form whose `styles` describe its complete appearance.

`navigation` and `actions` are declarations. `style: custom` means that the page tree contains its own page buttons.

**Short form.** A new form needs no design work: a page without `items` shows its questions in order with their wording and the default control of their type, repeating groups as tables with Add, Remove, Up and Down, and the standard action bar. A report sheet with neither `marks` nor `body` lists every question with its answer.

### Commands

Built in: `save`, `saveExit`, `exit`, `print` (browser print), `nextPage`, `previousPage`, `refreshChart`, and `page` with argument `page`. Others are written in `behaviour.commands` as a list of steps. `with` passes arguments, so one command can serve many cells:

```json
{"commands": {"pick": {"arguments": {"target": "item"}, "steps": [
   {"do": "choose", "options": ["+ve", "-ve", "N/A"], "as": "picked"},
   {"do": "assign", "assign": [{"item": {"var": "target"}, "value": {"var": "picked"}}]}]}}}
```
```json
{"kind": "field", "item": "proteinWeek12", "commands": {"doubleClick": {"name": "pick", "with": {"target": "proteinWeek12"}}}}
```

A step whose `when` is false is skipped. Cancelling `confirm`, `choose` or `ask` ends the command without a change. All assignments of one step are calculated first and then applied together as one edit. Everything a command assigns is an ordinary edit by the clinician: it marks the form as changed, runs automatic calculations and is checked by the server.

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
10. A package can only restrict access. It cannot grant a privilege, name a table, run SQL, call an address or load code.

## Registration

`entries[0]` is the form. More entries are presets of it: they share its history and differ in `parameters`. `offerNew` and `order` are defaults that the site's Select Forms screen overrides. `aliases.names`, `classes` and `paths` are the original identities. They are matched exactly, must be unique across the installed generation, and select a definition; they never select a file. An address alias states which request parameter carries the patient and the record if they are not `demographic_no` and `formId`.

## Compilation

The compiler refuses a package before it is served, with the file, JSON pointer and rule that failed and no clinical content. Besides the schemas it checks: digests and the complete file list; one owner per answer; every reference (question, command, operation, message, asset, page, plot, report); expression types; argument types at each use of a command; dependency cycles among calculations, derived values and copies; that the operations and the site and user settings in use equal `requires.operations` and `requires.settings`; that every question has a storage field, or none does for the generic backend; that every question is printed, listed as `unplaced`, or the report is a document sheet that contains it; bounded work.
