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
  generations/<name>/policy.json  approved digests, grants of operations, settings, sources, addresses and names, required packages (policy.schema.json)
  generations/<name>/inventory.json  historical sources of this site (inventory.schema.json)
  generations/<name>/packages/<id>/<release>-<first 12 of digest>/   immutable package directory
```

The root is `/var/lib/carlos-emr/native-forms` unless the CARLOS property `carlos.forms.root` names another directory.

Releases that saved records refer to stay in every later generation with state `history`. Such a release needs the same grants of operations, settings and sources as an active one, but none for addresses and names, because it answers none. An installer writes a complete new generation, verifies it with `io.github.carlos_emr.carlos.form.engine.catalog.VerifyFormsMain` from the application's own classes, and replaces `CURRENT` with one atomic rename. A rollback renames it back. CARLOS checks `CURRENT` at most every five seconds when a form page, the chart or the report asks for the catalogue. It compiles the new generation completely before it uses it and keeps the old one if the generation as a whole cannot be read. **One faulty package does not affect another**: it gets a state and the rest of the generation is used. An open editor keeps the plan of its manifest digest. The content of the packages in use is compared with the policy again every hour.

**Two active packages that claim the same form, name, address or source, or that both have `attachable` records**, are both refused for new records, and what they contest leads nowhere. The installer refuses such a generation, and `VerifyFormsMain verify` names both packages. If one is in use anyway, saved records stay readable: the exact release of a record is still known and opens it for reading, together with the problem that administrators see. What only one package claims goes on working.

**A fault does not give anything back.** The addresses and names that the policy grants to an active package stay with it while it is damaged, missing, not approved or contested. `FormCatalog.routeProblem` and `nameProblem` say why, and the web layer answers with that explanation instead of passing the request to the original page. The site's own files are enough to know them, so nothing in the package has to be readable: the grants of the policy, and the names and the record table that the inventory gives to the granted sources.

An empty or missing root is a valid installation with no forms. History stays listed from the site inventory and the release table.

### Handler states

`AVAILABLE`, `MISSING` (nothing installed), `UNREADABLE`, `INVALID` (specification), `UNSUPPORTED` (operation or specification version), `NOT_APPROVED` (digest not in the policy, or an operation, a source, an address or a name not granted), `RELEASE_MISSING` (the record's own release), `REVOKED`, `STORAGE_MISMATCH` (relation or column), `STORAGE_UNAVAILABLE` (database error). Every state has a stable code, a sentence for clinicians without technical content, and a detail for administrators without clinical content.

## Answers

`Answer` keeps the state and the exact text: `NULL` (stored as SQL NULL or never answered but recorded), `BLANK` (recorded as empty), `VALUE`, `UNREPRESENTED` (stored value that the question type cannot express; text is what is stored). A question without an entry is absent. Canonical text: boolean `true`/`false`; decimal in plain notation as entered; date `yyyy-MM-dd`; choice code; otherwise the text.

A record is identified by `RecordRef(source, id)`: `source` is the inventory key of a mapped source, or the form id for the generic backend; `id` is a positive INT in both. Addresses carry `formId`.

## Save transaction

1. The editor token resolves to patient, user, plan digest, base record, baseline fingerprint, appointment and the opening day. The browser sends none of these.
2. `REQUIRED`, `READ_COMMITTED`: lock the `demographic` row, look for the receipt, lock and re-read the base record, compare the fingerprint. A different fingerprint is `409 stale`.
3. Apply the patch to the stored answers. Recalculate what the changed answers feed. Check lengths, types, locked calculations, required answers and the `error` checks of the submission. A `confirm` check passes if the browser reports its id as accepted.
4. Append a revision through the backend, run the `effects` of the submission, write the receipt and release pin (`native_form_ledger`), read the new revision back and compare it exactly. Any failure rolls everything back.

The same receipt with the same content returns the first result; with other content it is `409 conflict`. Drafts use the same patch, are private to the user and never appear in the chart.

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

**Nothing that is stored is hidden.** A stored value has no visible place if its column has no question, its question belongs to another shape of the source, or the control of its question is `hidden`. Such a value is listed with the record when it holds something: it is not NULL or blank and differs from the `default` that the package declares for it. A package gives a column without a question its label and default under `storage.retained`, and a hidden question its default under `layout.controls.<id>`, for example `false` for a tick box that every old record holds as 0. It chooses the list:

| `group` in `storage.retained[]`, or in `layout.controls.<id>` with the control `hidden` | Listed |
|---|---|
| `answers`, also when the key is missing | On the page, in history, in the export and on paper |
| `details` | Folded on the page, in history and in the export, but not on paper |

`details` is only for a value that the original never printed and that nobody could type: a copy of patient, clinic, clinician or technical details. A letter that leaves the clinic does not carry them. A value that somebody could have typed is one of the `answers`. A report prints a value of either group in its own place when it names it.

A column that the package does not name at all is in `answers` under its own name.

**The page of the last save.** `storage.record.page` names the column that keeps it and the code of each page: `{"column": "last_page", "codes": {"page-1": "pg1", "page-2": "pg2"}}`. Every revision writes the code of the page it was saved on. The record then opens on the page of the address, of the entry or address alias, of the stored code, or on the first page, in this order. A code that names no page is not changed until the next save. The page is no answer: turning it does not change the record, and it is not listed.

A package names a source key. The key of a relation that already exists is its table name, because the migration registers every form table of the site under that name; the inventory refuses a second key for rows that a source already has, and says which key to use. The relation and its identifying columns come from `native_form_source`, are checked against `information_schema`, and only then quoted. A column name from a package is used only if the granted relation has a column with exactly that name.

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

Original addresses are matched by `aliases.paths` before the legacy views and forwarded with their parameters. Only an address that the policy grants to the package is matched, because it could belong to a page that CARLOS still serves.

### Page data

`form.jsp` renders the CARLOS chrome and one `<script type="application/json" id="native-form-data">`:

```json
{"contract": 1,
 "form": {"id": "", "edition": "", "release": "", "title": "", "language": "en", "manifest": "", "entry": ""},
 "record": {"id": null, "isNew": true, "isReadOnly": false, "isLatest": true, "created": null, "edited": null, "author": null, "origin": "carlos", "page": null, "firstRelease": "1.0.0"},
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
 "undisplayed": [{"label": "", "text": "", "group": "answers"}],
 "notices": [{"severity": "info", "text": ""}],
 "draft": null, "messages": {}, "clinic": {"today": "2026-01-31", "timeZone": "America/Toronto"}}
```

`behaviour` is the package's behaviour without prefill, effects and operation bindings that only the server uses. Only facts that a browser expression mentions are included. A failed or denied operation has its state and no rows. `record.firstRelease` is the release that saved the first revision of the record, for a new record the release of the package itself. It is `null` for a record that the earlier program began, and the key is absent when the first revision could not be read; then every condition that uses `savedBefore` is unavailable.

### Save

```json
{"token": "", "receipt": "uuid of this attempt, repeated on retry", "submission": "save", "page": "page-1",
 "set": {"linkId": "text", "flag": true, "cleared": null},
 "rows": {"group": [{"key": "1", "set": {}}, {"key": "new-1", "set": {"linkId": "text"}}]},
 "accepted": ["check id"], "refresh": ["linkId whose chart value was accepted"], "timed": false}
```

`rows` holds the complete ordered list of keys of each changed group; a missing key removes that row. Response: `{"record": {…}, "token": "next token or null", "then": "stay", "effects": [{"id": "", "state": "done"}], "notices": []}`. Refusal: `{"error": {"code": "stale", "message": "", "items": [{"item": "linkId", "message": ""}], "confirm": [{"id": "", "message": ""}]}}` with 400 `invalid`, 403 `denied`, 409 `stale` or `conflict`, 422 `check`, 503 `unavailable`. Requests carry the `CSRF-TOKEN` header.
