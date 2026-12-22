# Runtime, storage and interfaces

This page is the agreement between the parts of the engine. Java lives in `io.github.carlos_emr.carlos.form.engine`:

| Package | Responsibility |
|---|---|
| `spec` | Strict JSON, schema validation, `SpecException` with file, pointer and rule |
| `plan` | Immutable compiled definition (`FormPlan`) |
| `compiler` | Package directory → `FormPlan`, cross-reference and type checks |
| `catalog` | Installed generation, policy, aliases, plans by manifest digest |
| `expression` | Typed expressions (Java); the browser twin is `js/native-form/expression.js` |
| `store` | Answers, records, generic and mapped backends, save transaction |
| `operation` | Facts, reads, lookups, writes, links |
| `report` | PDF overlay, document sheets, plots |
| `history`, `availability` | One history service for every caller, handler states, administration report |
| `web` | Struts actions, page assembler, commands |

No class, resource, test fixture name in production code, or setting may contain a form identity. `FormEngineArchitectureUnitTest` checks this against the installed qualification packages.

## Installed generation

```text
<carlos.forms.root>/
  CURRENT                         one line: generation name
  generations/<name>/policy.json  approved digests, grants, required packages (policy.schema.json)
  generations/<name>/inventory.json  historical sources of this site (inventory.schema.json)
  generations/<name>/packages/<id>/<release>-<first 12 of digest>/   immutable package directory
```

Releases that saved records refer to stay in every later generation with state `history`. An installer writes a complete new generation, verifies it with `io.github.carlos_emr.carlos.form.engine.catalog.VerifyFormsMain` from the application's own classes, and replaces `CURRENT` with one atomic rename. A rollback renames it back. CARLOS checks `CURRENT` at most every five seconds when a form page, the chart or the report asks for the catalogue. It compiles the new generation completely before it uses it and keeps the old one if the generation as a whole cannot be read. **One faulty package does not affect another**: it gets a state and the rest of the generation is used. An open editor keeps the plan of its manifest digest.

An empty or missing root is a valid installation with no forms. History stays listed from the site inventory and the release table.

### Handler states

`AVAILABLE`, `MISSING` (nothing installed), `UNREADABLE`, `INVALID` (specification), `UNSUPPORTED` (operation or specification version), `NOT_APPROVED` (digest not in the policy, or source not granted), `RELEASE_MISSING` (the record's own release), `REVOKED`, `STORAGE_MISMATCH` (relation or column), `STORAGE_UNAVAILABLE` (database error). Every state has a stable code, a sentence for clinicians without technical content, and a detail for administrators without clinical content.

## Answers

`Answer` keeps the state and the exact text: `NULL` (stored as SQL NULL or never answered but recorded), `BLANK` (recorded as empty), `VALUE`, `UNREPRESENTED` (stored value that the question type cannot express; text is what is stored). A question without an entry is absent. Canonical text: boolean `true`/`false`; decimal in plain notation as entered; date `yyyy-MM-dd`; choice code; otherwise the text.

A record is identified by `RecordRef(source, id)`: `source` is the inventory key of a mapped source, or the form id for the generic backend; `id` is a positive INT in both. Addresses carry `formId`.

## Save transaction

1. The editor token resolves to patient, user, plan digest, base record, baseline fingerprint, appointment and the opening day. The browser sends none of these.
2. `REQUIRED`, `READ_COMMITTED`: lock the `demographic` row, look for the receipt, lock and re-read the base record, compare the fingerprint. A different fingerprint is `409 stale`.
3. Apply the patch to the stored answers. Recalculate what the changed answers feed. Check lengths, types, locked calculations, required answers and the `error` checks of the submission. A `confirm` check passes if the browser reports its id as accepted. The server decides which questions are open; an accepted check that does not fail now means that the browser is out of date and is refused (422).
4. Append a revision through the backend, run the `effects` of the submission, write the receipt and release pin (`native_form_ledger`), read the new revision back and compare it exactly. Any failure rolls everything back.

The same receipt with the same content returns the first result; with other content it is `409 conflict`. Drafts use the same patch, are private to the user and never appear in the chart.

What the clinician was asked and has confirmed is kept with the revision: one row in `native_form_delivery` under the receipt of the save, effect `form:confirmed`, with the ids of the checks as its result.

A release that `releaseProblem` names can be read and printed. Saving, drafts and operations are refused with 503, also for an editor that was opened before; a repeated receipt of an earlier save is still answered.

### Results without their chart data

A calculation can use the result of an operation, directly, through a derived value or through another calculation. The operation can be denied (the user may not see the data) or have failed (trying again can help).

| Case | Rule |
|---|---|
| No input of the calculation changed | The stored answer stays, without a word. Opening a record never recalculates it |
| An input changed | The stored answer stays visible, marked as not recalculated. The save is refused with 422 and an entry in `confirm` whose id is `calculation:<linkId>`. It succeeds when that id is in `accepted`, or when the calculation allows an override and the clinician entered a value |
| New record | The answer stays missing, never zero, with the same question |
| An input of the calculation is missing | This is not a failure. The declared empty result applies |

The server finds these cases itself. An accepted `calculation:` id that was not needed is ignored, because the server can have data that the browser lacks, and the calculated result is stored. A timed save is refused instead of asked about; the browser keeps a private draft. A denied operation says that the information is not available to the user and nothing else about it.

The server does not run operations again at save. It uses the results of the opening and of every later successful `invoke` of the same editor, so calculation and screen agree. The first success after a failure fills a new record; on a saved record it takes effect when an input changes.

### Prefilled answers that are not saved yet

A `page` or `offered` prefill is shown but is not part of a save until its page is saved or the clinician changes it. A result that comes from it waits with it, so a record never holds a new result without the answer behind it.

### Open editors

The token names an editor in the session of one user account. A session keeps the 64 forms that were used last; the token of an older one is refused with a message that says why, and the browser keeps the answers. After a save the previous token only repeats that save.

An operation always receives the reference of the opened record, also for reading, printing and drafts. An operation that is meant for a new record, such as the clinician of an order, refuses when there is one.

### Tables

`native_form_ledger` (existing) holds the receipt and the release pin of each engine record, whatever the backend. New, InnoDB, idempotent, with `lastUpdateUser` and `lastUpdateDate`:

| Table | Holds |
|---|---|
| `native_form_source` | Site inventory: source key, label, relations and their identifying columns, access policy, how rows are counted, write mode, frozen high-water identifier and next identifier |
| `native_form_release` | Every release that was ever used: form key, edition, release, specification, language, label, manifest digest |
| `native_form_instance` | One record: patient, form key, creator, appointment, and for a continuation the source record it started from |
| `native_form_revision` | Append-only. Number within the instance, INT identifier for addresses, author, time, submission, complete, release, canonical JSON snapshot and its SHA-256 |
| `native_form_answer` | Typed copy of the snapshot for reporting: link id, row key, ordinal, state, exact text, decimal, date, code |
| `native_form_draft` | Private unsaved patch of one user for one record |
| `native_form_delivery` | Work for another system: pending, sent, acknowledged, failed |

The snapshot is the clinical record; answers are derived from it in the same transaction. The latest revision is the highest number of an instance. No table of the engine is ever updated except draft, delivery, the next identifier of a source and the inventory.

**Mapped** (`append`): every revision inserts a complete new row and its child rows in the existing relations, so all existing readers continue to work. The interpreter reads the live column list, copies every column of the locked base row byte for byte, replaces only the columns of edited answers, `columns`, `record.author` and `record.edited`, inserts, and compares. **Continued** (`frozen`): the source relation is never written. The first edit of a source record starts an instance with that source record as its origin; new identifiers continue above the high-water mark, and history shows both as one list.

A package names a source key. The relation and its identifying columns come from `native_form_source`, are checked against `information_schema`, and only then quoted. A column name from a package is used only if the granted relation has a column with exactly that name.

## HTTP

All routes are extensionless Struts actions in `struts-form.xml`. Reads need `_form` r and `_demographic` r for the patient, saves `_form` w, plus the package's own restrictions.

| Route | Method | Purpose |
|---|---|---|
| `form/native` | GET | `form`, `demographic_no`, `formId` (absent or `0`: new or latest by capture mode; `new`; `latest`; a number), `entry`, `page`, `view` (`edit`, `print`, `history`), `appointmentNo`, declared parameters |
| `form/nativeSave` | POST JSON | Save. Also timed saves |
| `form/nativeDraft` | POST JSON | Keep or discard a draft |
| `form/nativeInvoke` | POST JSON | Read, lookup or confirmed write operation |
| `form/nativeReport` | POST | PDF of a saved record, or of unsaved answers when the report allows it. The response is `application/pdf` |
| `form/nativeAsset` | GET | `manifest`, `path`. Immutable, only an asset of an approved package, only for a signed-in user with `_form` r |
| `form/nativeExport` | GET | One saved record as FHIR R4 QuestionnaireResponse JSON that names the exact Questionnaire version |
| `form/nativeHistory` | GET | History list of one form and patient |
| `form/nativeHandlers` | GET | Administration report (`_admin` or `_admin.eform` … read) |

Opening, saving, printing, exporting, a refused access and a missing handler are audited with form id, record and outcome, never with answers. Requests with duplicate parameters or an unknown record are refused. All pages use one content security policy: scripts and styles from this server only, no inline script or handler.

Original addresses are matched by `aliases.paths` before the legacy views and forwarded with their parameters.

### Page data

`form.jsp` renders the CARLOS chrome and one `<script type="application/json" id="native-form-data">`:

```json
{"contract": 1,
 "form": {"id": "", "edition": "", "release": "", "title": "", "language": "en", "manifest": "", "entry": ""},
 "record": {"id": null, "isNew": true, "isReadOnly": false, "isLatest": true, "created": null, "edited": null, "author": null, "origin": "carlos", "page": null},
 "editor": {"token": ""},
 "urls": {"save": "", "draft": "", "invoke": "", "report": "", "asset": "", "history": "", "form": ""},
 "questions": {"linkId": {"type": "text", "text": "", "page": "page-1", "group": null, "options": [{"code": "", "display": ""}], "required": false, "readOnly": false, "maxLength": 255}},
 "groups": {"linkId": {"text": "", "page": "page-1", "items": [], "min": 0, "max": 50}},
 "layout": {}, "behaviour": {}, "plots": {}, "reports": {"id": {"title": "", "shows": "saved", "selections": [{"id": "", "label": ""}]}},
 "answers": {"values": {"linkId": ["VALUE", "text"]}, "rows": {"group": [{"key": "1", "values": {}}]}},
 "initial": {"linkId": ["VALUE", "prefilled, not yet saved"]},
 "facts": {}, "results": {"operation": {"state": "ok", "rows": []}}, "parameters": {},
 "links": {"name": {"url": "", "width": 800, "height": 600}},
 "chartRefresh": [{"item": "", "label": "", "stored": "", "chart": ""}],
 "undisplayed": [{"label": "", "text": ""}],
 "notices": [{"severity": "info", "text": ""}],
 "draft": null, "messages": {}, "clinic": {"today": "2026-01-31", "timeZone": "America/Toronto"}}
```

`behaviour` is the package's behaviour without prefill, effects and operation bindings that only the server uses. Only facts that a browser expression mentions are included. A failed or denied operation has its state and no rows.

### Save

```json
{"token": "", "receipt": "uuid of this attempt, repeated on retry", "submission": "save", "page": "page-1",
 "set": {"linkId": "text", "flag": true, "cleared": null},
 "rows": {"group": [{"key": "1", "set": {}}, {"key": "new-1", "set": {"linkId": "text"}}]},
 "accepted": ["check id"], "refresh": ["linkId whose chart value was accepted"], "timed": false}
```

`rows` holds the complete ordered list of keys of each changed group; a missing key removes that row. Response: `{"record": {…}, "token": "next token or null", "then": "stay", "effects": [{"id": "", "state": "done"}], "notices": []}`. Refusal: `{"error": {"code": "stale", "message": "", "items": [{"item": "linkId", "message": ""}], "confirm": [{"id": "", "message": ""}]}}` with 400 `invalid`, 403 `denied`, 409 `stale` or `conflict`, 422 `check`, 503 `unavailable`. Requests carry the `CSRF-TOKEN` header.
