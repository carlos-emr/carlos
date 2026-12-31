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
| `web` | Controllers, page assembler, commands |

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

**Opening and exporting an earlier record.** The optional `opens` list on an active package grants it permission to present the named manifests for normal use. This includes ordinary printing. FHIR export of a pinned revision always loads the release that captured it. It refuses to substitute a presenter when the writing release is missing, unreadable or revoked. Records that predate release pinning use the installed reader for their source.

**Correcting printed output.** After comparing the rendered pages, a site can approve a new release specifically for printing corrected copies of older saved records. Pass `--print-correction <earlier-manifest-sha256>` when installing the new release. Its policy entry lists those exact digests in `printCorrections`. Keep each original installed as `history`. The same manifest cannot also appear under `opens` on that release. Approval applies only to this target release. It never changes which release opens, edits or exports a record.

The installer and runtime check for one readable earlier package of the same form, region and edition. Neither may have alternate presentations. Both need reports with the same content, bindings and expressions. CARLOS compares the Questionnaire without its release number, the embedded layout and companion digests, and the report definition. It permits replacement artwork at the same paths and placement or typography changes on top-level text, mark, caption and note marks. Check the artwork, coordinates and meaning of every affected box before approving. The comparison cannot interpret wording embedded in artwork. A report may use an unchanged derived expression only when its entire chain of inputs comes from the saved answers, their rows and immutable record metadata. A report that requires live data cannot be approved this way. A failed check prevents the replacement from becoming active.

The report dialog offers the original report or a corrected copy of the saved revision. The corrected copy bypasses save, editor changes, chart suggestions, opening operations and recalculation. It reads current patient identification for page headings. The server rechecks access and the approved manifest at print time. It marks the copy with the writing release, corrected release and date of the record, and audits the report and target digest. It makes no change to the revision or its answers. Both choices render a new PDF with the current print date. Keep any issued PDF separately when its exact bytes must be retained.

**Two active packages that claim the same form, name, address or source, or that both have `attachable` records**, are both refused for new records, and what they contest leads nowhere. The installer refuses such a generation, and `VerifyFormsMain verify` names both packages. If one is in use anyway, saved records stay readable: the exact release of a record is still known and opens it for reading, together with the problem that administrators see. What only one package claims goes on working.

**A fault does not give anything back.** The addresses and names that the policy grants to an active package stay with it while it is damaged, missing, not approved or contested. `FormCatalog.routeProblem` and `nameProblem` say why, and the web layer answers with that explanation instead of passing the request to the original page. The site's own files are enough to know them, so nothing in the package has to be readable: the grants of the policy, and the names and the record table that the inventory gives to the granted sources.

**Original pages that are still part of CARLOS.** Every writer of such a page calls `OriginalFormTable.requireWritable` before it adds a row. The call refuses when the engine has written to the table, or when an installed package claims its records, also one with a fault. This covers what the granted addresses do not: an address that the package leaves out, a window from before the installation, and, for a table that is frozen or has records of the engine, a server that cannot read its packages. New records of a form whose original table was empty go to the shared revisions; then only the installed package protects that table. `RemovedForms` explains the address of a form that CARLOS no longer has, because a bare "not found" would read like a lost record.

An empty or missing root is a valid installation with no forms. History stays listed from the site inventory and the release table.

### Handler states

`AVAILABLE`, `MISSING` (nothing installed), `UNREADABLE`, `INVALID` (specification), `UNSUPPORTED` (operation or specification version), `NOT_APPROVED` (digest not in the policy, or an operation, a source, an address or a name not granted), `RELEASE_MISSING` (the record's own release), `REVOKED`, `STORAGE_MISMATCH` (relation or column), `STORAGE_UNAVAILABLE` (database error). `WITHHELD` is about no form: see [Lists of saved forms](#lists-of-saved-forms). Every state has a stable code, a sentence for clinicians without technical content, and a detail for administrators without clinical content.

## Site writer selection

The application database represents one site. At activation CARLOS checks approved sources across the entire site, including the sources of alternate presentations. The shared migration creates `native_form_binding` once. Installing another package needs no DDL. The primary key is the logical form id. Each row records the writer, its numbering source where applicable, the manifest digest at the decision and evidence of generic and historical records. It contains no answers. The read-only CDS CLI consumes the same bindings.

For example, the sample `shape-map` has the historical reader `fakeShapes`. With the sample inventory approved and the tables absent or empty, new records use generic revision IDs under `shape-map`. When an installation already holds rows in that source, it keeps the granted mapped writer. Package files, release digests and saved identifiers stay unchanged. A source that exists only in another province must still have an unambiguous reviewed inventory entry. A missing metadata row is evidence of absence only with database-wide read privileges. A package must preserve site access restrictions when saving shared records.

### Preview and reconciliation

1. Stop imports and saves. Back up the database and the installed generation together. Rehearse on a disposable restored copy with the same grants and province. Run the existing generation verifier, activate the candidate there and inspect the administration report. Compare the following read-only query before and after activation.

   ```sql
   SELECT form_key, backend, source_key, HEX(manifest_sha256), evidence
     FROM native_form_binding ORDER BY form_key
   ```

2. Reconcile any conflicting claims, inaccessible tables, changed source keys, missing children or mixed histories with the site's import ledger. Check patient ownership, access, original identifiers, high-water marks and all links. A subsequent census cannot replace a writer. Keep an approved reader for each prior release. Do not delete historical rows, binding rows or release pins to clear a conflict.
3. To move a mapped source to continued storage, review a release with the same source key and `backend` set to `continued`, and a site inventory that freezes that source. Verify on the copy first. With all writers stopped, activate the frozen inventory and check the recorded high-water mark. After reconciling the binding, the site database administrator can change that single binding from `MAPPED` to `CONTINUED` in a transaction conditioned on the exact old form key, source, backend and manifest. Record the new manifest, operator and approval evidence, preserving the previous decision. Verify exactly one affected row before committing. Restart, verify the first continuation references the original and confirm that the original and its children are unchanged.
4. Before any new saves, rollback of a freeze requires restoring the matching backup and generation together. After saves, retain every writing release and the frozen source. Roll forward with a compatible reader. An ordinary package rollback can switch `CURRENT` back only if that generation includes every required reader and remains compatible with the binding.

### Rehearse an approved generation

Use a fresh disposable ON or BC database migrated by this build. The integration fixtures create synthetic patients and remove their records during cleanup. Never run these fixtures against a working clinic. Supply a local generation root with `CURRENT`, `generations/<name>/policy.json`, the approved inventory and the exact pinned packages. Use the policy and inventory reviewed for the test site. Never derive clinical grants from package requests.

```sh
mvn -Dgroups=integration \
  -Dtest=WriterBindingsIntegrationTest,PackageStorageMatrixIntegrationTest \
  -Dnative.forms.store.test.url="$DISPOSABLE_MARIADB_URL" \
  -Dnative.forms.province=ON -Dnative.forms.matrix="$TEST_GENERATION_ROOT" test
```

Repeat with BC and a separate database. Without the matrix property the release lanes compile a synthetic package that omits the backend. For a supplied generation compare each `MATRIX` line with the approved manifest list. Each line names the province, package, digest, writer, kind of report, outputs and revision mode. The fixture reopens each saved release through a separate read-only catalogue and checks the captured snapshot, author and times. Forms that forbid a second save must reject it and keep two independent records. These checks exercise storage and rendering. Browser authorization, actual CDS file delivery, import rehearsal, visual review, licensing and recipient acceptance require separate evidence.

See the [per-package stock ON and BC results](../evidence/stock-storage-7929.md) for the tested manifests, output paths and review limits.

### Capture boundaries

The application resource `cds-export/form-sources.json` describes physical ownership for historical data summaries, even without an installed package. Each indirectly owned child uses the same join keys and exact discriminators for patient scope and grouping. The separately pinned root may have no joined children. The shared schema catalogue still decides which tables and columns are eligible. The package selects its report, sheets and recipient mapping through `registration.chartExport`, `reports.json` and `exports.json`. Only relations granted to its historical reader are passed to the renderer. A generic package adds nothing to the physical inventory.

## Answers

`Answer` keeps the state and the exact text: `NULL` (stored as SQL NULL or never answered but recorded), `BLANK` (recorded as empty), `VALUE`, `UNREPRESENTED` (stored value that the question type cannot express; text is what is stored). A question without an entry is absent. Canonical text: boolean `true`/`false`; decimal in plain notation as entered; date `yyyy-MM-dd`; choice code; otherwise the text.

A record is identified by `RecordRef(source, id)`: `source` is the inventory key of a mapped source, or the form id for the generic backend; `id` is a positive INT in both. Links to a saved revision include both `source` and `formId`, even when the source is the form id. A saved report request carries `source` in its URL and the number as `record` in its body.

## Save transaction

1. The editor token resolves to patient, user, plan digest, base record, baseline fingerprint, appointment and the opening day. The browser sends none of these.
2. In a transaction of its own, `READ_COMMITTED`: lock the `demographic` row, look for the receipt, lock and re-read the base record, compare the fingerprint. A different fingerprint is `409 stale`.
3. Apply the patch to the stored answers. Recalculate what the changed answers feed. Check lengths, types, the limits of numbers and dates, locked calculations, the requirements and the `error` checks of the submission, and, when it completes the form, the `required` answers. A `confirm` check passes if the browser reports its id as accepted. The server decides which questions are open; an accepted check that does not fail now means that the browser is out of date and is refused (422).
4. Append a revision through the backend, run the `effects` of the submission (those with `assign` first, see below), write the receipt and release pin (`native_form_ledger`), read the new revision back and compare it exactly. Any failure rolls everything back. The only differences that are accepted are those that the package declares itself: a question that was never answered whose column says `"unset": "zero"` is stored as 0, and one that the clinician emptied follows `cleared`. A column that is left out of a new row must hold its own default, a stamped date of the edit must be the day of this save (also in a record that is edited, when `record.edited` has an `item` and `"set": "revision"`), and a stamped date of creation the day on which the window was opened. One more comes from the column type: `char(n)` drops blanks at the end, so they are left out before the length is checked, and `90 ` is stored and shown as `90`. Tabs, line ends and other spaces stay.

   A `date`, `datetime` or `time` column without NULL has no value for "not answered". Without a rule an empty answer is refused there ("cannot be left empty"), also in a new record. A stored `0000-00-00` stays as it is until somebody enters a date.

   A yes or no question that nobody has answered is never stored as No on its own. Without a rule the column gets NULL. A column that cannot be NULL needs both `unset` and `cleared` in the package, for example `"zero"`, and the form is not available before. `"zero"` belongs to a yes or no question only, and the compiler refuses it everywhere else: a 0 in a box for a number would look like an answer that somebody gave. So a number needs a column that can be NULL.

   Text with a control character other than a tab or a line break, or with half of a surrogate pair, is refused with the name of its question. The page says so at the question before it sends anything, and a draft keeps the text as it was entered.
   A text that is too long is refused with its length and the limit. Some columns, for example `text`, have their limit in bytes, and there an accented letter counts more than once.

**An answer that takes what a write gave.** `assign` of an effect names questions that nobody can edit and an expression for each, in which `{"var": "row"}` is the result of the write: `"assign": {"episode": {"number": {"var": "row", "field": "id"}}}`. Such an effect is carried out before the revision is written, after the locks of step 2 and the checks of step 3, in the same transaction and in the order of the file. The revision, `storage.columns`, the other effects and the comparison see the assigned answers, so the record and what it opened elsewhere in the chart name each other after one save. If anything fails, neither is written. An effect that does not run assigns nothing, and the answer stays what it was. Whether and with what the other effects run is decided again with the new answers; when one of them is then due and cannot be carried out, the save is refused with its question (`effect:<id>`) and nothing has been written. The compiler refuses an operation that needs the saved record, an effect that runs once for each row, and a calculation or copy that reads an assigned question, because it has run before the write; a derived value follows. A repeated request with the same receipt runs nothing again and gives the same answers as the first time.

A save, a draft and an operation that writes begin their own transaction. When the code that calls them has one open, they are refused with 503 and nothing is written, whatever its isolation is: the answer would say "saved" before anything is committed, and the caller could still roll it back.

When the server asks for further confirmation, the editor resubmits the same answers and row keys with the additional approvals and a new receipt. Edits made while waiting remain unsaved and require their own checks.

A connection that breaks while the database commits leaves the outcome unknown. The answer is then 500 `uncertain`, never "nothing was saved", and the browser repeats the request with the same receipt.

The same receipt with the same content returns the first result; with other content it is `409 conflict`. When the repeat finds the save done, a draft of this window that was kept while the outcome was unknown is removed if it holds nothing beyond that request; one with other or more answers stays, and `hasDraft` of the reply says so. The page then settles it at once: what is unsaved now is kept as a new draft and takes its place, and when nothing is unsaved the draft is removed. Without that the next new form would offer answers that are saved already, or that the clinician has taken back. When it does not succeed, the page tries again with its timer and when the clinician leaves. A save that closes the record leaves no draft, because the window has no editor any more that could settle it. When the repeat itself carries out the save, every draft of the window is removed, as with any save. The page cannot tell the two apart, so after a save that was confirmed at its repeat it first keeps what was entered since then as a new draft, and only then examines it, asks or saves again. A user whose editor is gone, for example after signing in again, is told that the save of that receipt was carried out, and the same for an operation that was confirmed outside a save. After that answer to a save the page shows these words and what was entered later, and saves nothing more. Drafts use the same patch, are private to the user and never appear in the chart. A form keeps them unless its package says `"autosave": {"mode": "off"}`.

Automatic cleanup sends `action: "discard"` with `automatic: true` when the editor has no changes. It clears only editable changes and preserves draft answers excluded on restore. The editor checks availability even on the same release and record. It names unavailable questions and leaves out a whole repeating group if one of its draft answers is unavailable. The reply’s `hasDraft` flag tells the editor whether any draft remains. Explicit discard removes the whole draft, including those retained answers. Confirmation of a private draft applies only to the answers sent.

The server filters the draft before offering it. If the editor still cannot apply an offered field or row, it restores nothing and names the incompatible fields or groups. The page and current answers stay unchanged. The offer remains pending, so hiding the window and timed saves cannot overwrite the draft. A manual save sends `keepDraft: true`. The user can still explicitly discard the draft.

A draft is offered at the next opening of the same record by the same user, also after a new sign-in. It has no end date: it stays until its answers are saved, or until the same user discards or replaces it. Nobody else sees it or learns that it exists. A form in which nothing was edited keeps none. When the draft was started from another version of the record or of the form, `draft.isOlder` is `true` and `draft.notice` says so in the language of the page. The page shows this sentence with the offer and removes it with the offer, so it is not one of the `notices`. The offer has only what still fits, and rows of another version never do. Before applying the draft the editor asks about replacements, including changes to mirrored or mutually exclusive answers and edits that cleared an answer. The sentence names each question and group that is left out, and says when some are no longer in the form: a save of the rest removes the whole draft. When nothing fits any more, `set` and `rows` are empty and the page offers only to discard the draft. As long as the clinician has not decided, a save sends `keepDraft` and leaves the draft alone. With `off` nothing is kept on the server: after the end of a session the answers stand only in the page that is still open.

What the clinician was asked and has confirmed is kept with the revision: one row in `native_form_delivery` under the receipt of the save, effect `form:confirmed`. Its result lists the ids of the checks and every stored result that does not belong to the answers beside it, with the reason (`{"outdated": "dose", "state": "FAILED"}`; `DENIED`, `FAILED` or `UNREADABLE`). A later opening, save and print of that record reads it.

**Checks of what was edited.** A check with `"scope": "edited"` concerns the answers that changed since the window was opened, not only since the last save. An error that an earlier save allowed therefore still prevents the completion, and an old answer of the opened record never does. A timed save that makes a revision runs the error checks of `save`; when one fails there is no revision, and the browser keeps the answers as a private draft.

**Effects** run once for each edit. An answer counts as edited when its value differs from what the window showed at the opening. A suggestion that is confirmed, or typed again with the same value, has not changed, so an effect whose `edited` names it does not run. An effect whose `edited` names questions of one repeating group runs once for each row in which one of them was edited, and its condition and input read the answers of that row. What was edited before a save that does not run an effect waits for the submission that does: `save`, then `saveExit` writes the chart entry of both. A timed save never writes into the chart. The answer of a save names every waiting effect, the submissions that write it and the questions that it is about.

An operation is told whether the clinician entered or changed something that its input names since it was last written in this window. Without that it only repeats what the record said, and it may leave out what the clinic has removed from the chart in the meantime. An operation that did something else than the form asked says so in a sentence (`form.engine.operation.*`), which is a warning in `notices` of the save, or `message` of a command. The sentences are kept under the receipt, effect `form:told`, and a repeated request gives them again. An operation that does not report success undoes the whole save.

**Which record is changed.** With the generic and the continued backend a record is a chain of revisions; an older one opens for reading, with a link to the newest. A frozen source takes no more rows, so everything that the engine has saved is newer than all of them, also when an old row has a date in the future. A mapped source cannot say whether a row corrects another one or belongs to another day. An older row can be edited, but the page names the newer one, and the first save asks (`newer:<id>`). Opening and saving use the same rule, for the chart that was asked for; a newer record in a merged chart is a notice with a link. When the old row that a record continues stands in the chart of another patient, the record is refused, because its answers could be those of the other one. A new record is treated alike: when somebody has saved a record of this form for this patient since the window was opened, the save asks once (`newer:<id>`), because whoever opens the newest record afterwards does not see the other one. A longitudinal form has one record, so there the second save is refused as `stale`.

A release that `releaseProblem` names can be read and printed. Saving, drafts and operations are refused with 503, also for an editor that was opened before; a repeated receipt of an earlier save is still answered.

### Results without their chart data

A denied or failed operation is not an empty chart. A calculation, a prefill, a comparison with the chart, a check, a dependency or a condition can use its result, directly, through a derived value or through a calculation. The operation can be denied (the user may not see the data) or have failed (trying again can help). Everything that is made of it is then unavailable too: also `missing(…)` of it, and a value for which another branch would have given an answer.

| Where it is used | What happens |
|---|---|
| Prefill, comparison with the chart | The question gets no value and the page says why |
| Check that prevents a save | It counts as a question to the clinician with the id `unchecked:<check id>` |
| Rule that a question has to be answered | The same with the id `required:<linkId>` |
| Dependency that shows, enables or clears | The question stays open and keeps its answer |
| `value`, `each`, and any node whose `when` reads it | "Not available" stands in its place, once for each node: two alternatives with opposite conditions say it twice. The words of `unavailable` are in the notice at the top, with the reason and "Try again" |
| Command, effect | It does not run; an effect asks with `effect:<id>`. This is so too when its condition is what cannot be known, and when the user has no right to that entry: the answers can always be saved without it |
| Report | A saved record prints with its stored answers and names what could not be read. Unsaved answers print with a mark that they are not saved, and are not printed when a check or a result is open. The mark stands only when something on the paper is not saved, or when a printed result or copy is made of an answer that is not saved. A suggestion that waits elsewhere has no mark, and one that is printed has its own remark. A question that cannot be read (its stored text is damaged, or its column does not exist here) is named at its place. Where `refuseWhen` or `requires` of the report reads such a question, the report is refused with that reason |

A calculation has more rules:

| Case | Rule |
|---|---|
| No input of the calculation changed | The stored answer stays, without a word. Opening a record never recalculates it |
| An input changed | The stored answer stays visible, marked as not recalculated. The save is refused with 422 and an entry in `confirm` whose id is `calculation:<linkId>`. It succeeds when that id is in `accepted`, or when the calculation allows an override and the clinician entered a value or removed the stored one |
| New record, new row of a repeating group | The answer stays missing, never zero, with the same question |
| An input of the calculation is missing | This is not a failure. The declared empty result applies |

**A stored answer that its question cannot express** (`UNREPRESENTED`, a 7 in a tick box for example) has no value in an expression. For a calculation or a check that is not the same as an empty answer: a score without it would be too low, and would change by itself with the next edit. So a calculation that reads one, directly, through a derived value or through another result, follows the table above, and a check that reads one asks with `unchecked:<check id>`. Removing or replacing the answer counts as a change of the input.

A condition that reads such an answer is not known either, so nothing is hidden, demanded, locked or copied because of it:

| Condition of | What happens while the answer cannot be read |
|---|---|
| A page, or a question (`show`, `enable`) | It is shown and can be answered. Nothing is cleared |
| A requirement (`require`) | The save asks with `required:<linkId>`, and does not demand the answer |
| `lock` | The question is open |
| An element of the layout with `when` | It is shown if there is a question in it. Words without a question follow the condition as if the answer were empty, so that no sentence claims what nobody knows |
| A copy | Nothing is copied, not by a later copy to the same question either, and the question can be answered |

The opening of a saved record says so in a notice that names the questions and the targets of the copies. As soon as the clinician answers the deciding question the condition is known: then a copy begins, and an answer whose question does not belong to the form is cleared if the rule clears, as after a change from Yes to No. A question with `required` on such a page has to be answered before the form is completed, as on every page that is shown. A rule that reads the text of the answer (`written`) is certain. Prefills, commands and operations still read such an answer as an empty one, except where an operation or an effect needs it.

An entry in the chart that is made of such an answer, or whose `when` reads it, is asked about with `effect:<id>`, and the question is named. Confirmed, the answers are saved without the entry. Only where the operation can do without that input, and the input would be empty, the entry is made, and `notices` says which answer is missing in it. A write that a command starts is refused instead, because nothing can be confirmed there.

**A result that the clinician may type over** (`"override": "allowed"`) is stored as the page shows it. The page sends it whenever one of its inputs differs from the opened record, also when it equals the recorded answer and when the clinician removed it, except while it is marked as not recalculated. The server takes what is sent as the answer of the clinician and calculates only what is not sent.

**A new row** gets the results and copies of its group at once, on the page as on the server, also those that are made of nothing in the row: of an answer above the table, of the chart or of constants. No result is stored that the clinician could not see.

**While a save is under way** the clinician can go on. What was entered since counts against the record of that save, on the page as in the next save: an answer whose condition ended meanwhile is cleared, and a copy that began takes its answer, also when both are again as they were at the opening. A value that was typed over a result stays.

**An answer that excludes another one.** When the clinician chooses one of several `choices`, the page takes back the Yes of the others. A recorded Yes becomes a No, any other is again what it was. In a question that does not apply nothing takes its place, because the server accepts no answer there.

**An input that was typed again.** Once the clinician has changed an input of an automatic calculation in this window, the result follows the inputs, also when an input is back at its recorded answer. The page then sends the new result although none of its inputs is in `set`, and does so for a locked calculation as well. The server stores it: a locked one when it is what the calculation gives, one that can be typed over in any case.

The server finds these cases itself. An accepted `calculation:` id that was not needed is ignored, because the server can have data that the browser lacks, and the calculated result is stored. A timed save is refused instead of asked about; the browser keeps a private draft. A denied operation says that the information is not available to the user and nothing else about it.

The server does not run operations again at save. It uses the results of the opening and of every later `invoke` of the same editor, so calculation and screen agree. A new record always takes the result. On a saved record it depends on what was asked, and not on the number of tries, whether a later result replaces the recorded one:

| The last lookup, compared with the opening (after a save: with the last one before it) | A recorded result that is made of it |
|---|---|
| The same lookup with the same input, which had failed then | Stays: the answer comes late, but it is no news |
| Another input, or nothing was asked then, or it was answered then | Is calculated again. When the lookup failed, the result is marked, and the save asks with `calculation:<linkId>` |

What was asked in between does not count: back at the first input, the first row applies again. The reply of `form/nativeInvoke` says which row it is: `"renewed": true` for the second one.

So a laboratory result that is corrected while the form is open is saved as the clinician saw it, as with an accepted chart value; the next opening reads the corrected one.

**What the save itself has changed in the chart** is the one exception. After its effects the server reads again each operation that is loaded with the record, whose result an effect of the package uses in `when` or `input`, also through a derived value or another operation, and that one of these effects has changed ([operations.md](operations.md) names for each write what it changes); and with it every loaded operation that depends on one of these. It asks with the stored answers, because the next save compares with these. The next save of the window therefore knows the episode that this one has opened, also after a save that no command of the package follows, for example before printing or before leaving the page. What only somebody else can have changed is not read again: the clinician has not seen it, so an effect that compares with what was read still refuses. A loaded operation whose `when` does not hold any more keeps what it gave before.

These results count as new, so a calculation that reads one is made again at the next save, on the page and on the server. When such a read is refused or not allowed, the save stays valid, the earlier rows are dropped, and the next save asks about every effect that needs them. An error of the database undoes the save, because the database can have ended the transaction; nothing is saved then, and the page says so. A repeated request reads the chart as it is at that moment, while `assigned`, `stored` and `rowKeys` are those of the stored revision. A save after which the record cannot be edited reads nothing.

A result is remembered with the answers that were sent for it. When a lookup is repeated with the same answers and fails, the earlier rows stay valid. When it is repeated with other answers and fails, the earlier rows are dropped, because they belong to another question. An operation that needs an answer which is not there does not run: its state is failed, and the page says that nothing was looked up.

A question whose table or column does not exist at this site (`unavailable` in the page data) is shown as not available, never as unanswered. It cannot be edited, and everything that is made of it is unavailable as well. The questions of a list whose stored text cannot be read are treated alike. They are in `unreadable` too, so that the page says that the text is damaged and points to it; the text itself stands with the values that the form does not show (`undisplayed`), and the record cannot be edited.

A result that the clinician accepted stays marked (`outdated` in the page data) at every later opening, and a report prints the reason beside the value, as it marks a suggestion that nobody has confirmed. When its chart data can be read again at an opening, the right result is offered as a suggestion that has to be confirmed; only the clinician replaces what was recorded.

The mark belongs to the recorded answer beside the recorded answers it is made of, also when a later release no longer calculates that question. It goes when another answer is given or one of those answers changes (for a question that is calculated on command or no longer at all, only the first), and it comes back with them, on the page as on the server, until a save records something else: typing the old result again or turning a condition off and on does not make it a current one, and nothing is calculated from it. The page therefore sends no result that is made of it. The server cannot tell such a result from one that the clinician typed over (`"override": "allowed"`), and takes it as the clinician's.

### Prefilled answers that are not saved yet

A `page` or `offered` prefill is shown but is not part of a save until the clinician changes it. A `page` prefill is saved without that when its page is open at the save, and when any other answer of its page is new or different in this save, whichever page is open: after such a save the page counts as filled in, and nobody would make the suggestion again. New or different means compared with what the page showed when it was opened or last saved, by the clinician or by a rule, a confirmed suggestion included; another suggestion that still waits does not count. A saved record offers its `page` prefills again as long as nobody has filled in their page. Answers that the form gives by itself (`live`, `always` prefills, results, copies) do not fill a page in. A result that comes from it waits with it, so a record never holds a new result without the answer behind it. `waiting` in the page data and in the answer of every save names them. The page marks them on the screen and on paper and offers to confirm them; confirming one is sending it unchanged. A suggestion does not answer a question that has to be answered, and a save is refused when a new result was made with one. When a suggestion becomes an answer with a save and a result of it cannot be calculated, the save asks with `calculation:<linkId>`, as after an edit.

A `live` question shows the value of the chart at every opening for editing, in a new record as well as in a saved one, and the save stores it. It needs no prefill beside it.

What an opening shows on top of a saved record never reaches the rows of a repeating group, and a `live` value is no edit. So the compiler refuses a `live` question that an automatic calculation or a copy reads, and a `page` prefill that any calculation or copy in a repeating group reads. Otherwise the record would hold a new value beside the result of the old one, and nobody would be told. A calculation with `"mode": "command"` can read a `live` question, and outside of repeating groups a `page` prefill too, because its result stays as it is until somebody asks for a new one.

What reads such a result follows the result and not the answers behind it. When one of those answers changes, nothing is calculated again before the command runs, so the calculation that writes who has saved a page still names the one who did. For the same reason it does not wait for a suggestion behind the command, and nobody is asked about it.

A chart value that is longer than its question allows is shortened only if the package says so (`overflow`), or when nobody can edit the question. The page then names the question, also when the value was left out. **A number that stands for a person, a practice or a telephone is never shortened**, because a part of it is the number of somebody else, and neither is a code of a list: [operations.md](operations.md#numbers-and-codes) lists them. The compiler follows such a number through expressions, derived values, questions, rows and variables. It refuses `cut` and `ellipsis` for a prefill that reads one, and a `slice` of it wherever the result is shown, assigned or stored; `part` is for a part that is meant, such as an area code ([expressions](expressions.md)). With `blank` the answer stays empty, the page names the question whose number has to be written by hand, and the paper has no part of it. The same happens to such a number of a `live` question that does not fit, also when the record holds an older one: the older number would stand beside the name of today. A record that holds the shortened text does not differ from the chart. In a copy that nobody can edit, a character that the column cannot hold becomes `?`, and the page names the question; what the clinician types is refused instead.

In a mapped source every visit can be edited. When a newer record exists and chart values are offered for the older one, a notice names the day of that visit, so that nobody takes the values of today for those of that day.

A record can hold two answers of which only one can be right, because the earlier program allowed it. Both stay, and a notice at the opening names them.

### Open editors

The token names an editor in the session of one user account. A session keeps the 64 forms that were used last, and a page that is still open counts as used while it renews its editor. A page that is closed gives its editor back (`form/nativeWindow`), so it goes first; the token of an older one is refused with a message that says why, and the browser keeps the answers. After a save the previous token only repeats that save. A record that is opened for reading has a `readingToken` for its reads and lookups; no save, draft or write accepts it.

An editor goes on with the release it was opened with when a normal update installs a newer one. When that release is revoked or no longer approved, it can only be read.

An operation always receives the reference of the opened record, also for reading, printing and drafts. An operation that is meant for a new record, such as the clinician of an order, refuses when there is one.

### Paper

**Answers that are not saved.** A new form in which nobody entered anything prints at once and without a mark. When a new or changed form is printed, by the button Print, a step `print` without a `report`, or a report with `"shows": "current"`, the page asks first:

| Answer | What happens |
|---|---|
| "Save and print" | A save like the one of the button Save, with the question of `lifecycle.confirmSave` if the package has one. Then the paper, without a mark. When the save does not succeed, nothing is printed |
| "Print without saving" | The paper has the answers on the screen and the mark that they are not saved. The record stays as it was |
| "Cancel" | Nothing is saved and nothing is printed |

The page does not ask when the step itself saves: with `"save": "changed"` when there are changes, and with `"always"`. A step with a `report` has `changed` without the key, one without a `report` has `never`. Nobody has to declare the question, and no package can turn it off. A report with `"shows": "saved"` never prints an answer that is not saved. With changes that the step does not save, the page offers to save them first or to print the saved record. Answers that cannot be saved as they are, such as a text in a number, do not keep anybody from printing the pages; the page names them and the paper has the mark. A report is not made of such answers: the page offers its own pages or the saved record in its place, and the server refuses the request and names the questions. A check of the package that refuses the save does not keep anybody from printing either: the page names what is wrong and offers the report of the answers on the screen when it has `"shows": "current"`, otherwise its own pages, or the saved record. The same choices come when only the server finds something wrong, in the save that a print step does first. Only a check with `print` in its `on` stops the paper.

**What the paper shows.** It shows what the record holds, also when that cannot be right. When two members of an exclusive choice are both stored as yes, both are marked, and the contradiction is printed too. An answer that has only blanks, tabs and line breaks is printed like no answer: no note and no additional page. White space at both ends of a text is left out on paper only; the record, the history and the export keep it. The line with the name, sex and age of the patient stands above every page that the browser prints, unless the layout says `"patientLine": "screen"`. A PDF report names the patient with date of birth and health or chart number from the second page on and on every additional page, whatever `patientLine` says.

**The statement of confidentiality.** `PrivacyStatementAppendingFilter` leaves `form/native` and `form/nativeHistory` alone. A page of the engine that the browser prints includes `WEB-INF/jsp/form/engine/printed-end.jspf` as its last lines instead.

**The edges of a PDF report.** Every page has "Page n of m" and the day of printing at its foot, and the statement of confidentiality of the clinic. A sheet without room for all of a long statement shows as many of its first sentences as fit, and the whole statement stands on the added page if there is one; no page is added for the statement alone. A sheet without room for the first sentence says "Confidential". When answers are not saved, the words "UNSAVED ANSWERS" stand in bold in the line at the foot and once more at the upper edge, in both places outside the text of the form and outside every box of an answer, filled or empty. On a sheet whose upper margin is used they stand at the foot only, and on one without any room at the very upper edge. No mark is printed across a form.

### Two answers that exclude each other

Nothing is cleared by opening a record. While two members of a choice with the relation `exclusive` are both stored as yes, the screen shows both as marked and a notice names them. As soon as the clinician chooses a member, by a click or with a command, all others are no longer yes, also when the chosen one was marked already. That ends the contradiction.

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

A user has one draft for a new record of a form, and one for each record. A window names the moment of the draft that it kept or took over, and only this draft is replaced or discarded by it. A new draft of the window takes the place of every other one that it has, such as an older one that it went on with. Only an older one of which a part was left out stays beside it until a save, or until the clinician leaves without saving. A second window on the same record is therefore told that another draft exists.

**Mapped** (`append`): every revision inserts a complete new row and its child rows in the existing relations, so all existing readers continue to work. The interpreter reads the live column list, copies every column of the locked base row byte for byte, replaces only the columns of edited answers, `columns`, `record.author` and `record.edited`, inserts, and compares. **Continued** (`frozen`): the source relation is never written. The first edit of a source record starts an instance with that source record as its origin; new identifiers continue above the high-water mark, and history shows both as one list. Frozen sources that partition one table allocate identifiers together. The ledger uses the table, patient and identifier to identify each save.

**Every row of the record counts.** The site inventory says which relations belong to a source. A relation that the package has no child for is still read: its rows are listed with the record as they are, belong to its fingerprint, and go along with every copy. The form is not available when its child covers only some of the rows of such a relation, because nobody could say what is missing.

**A repeating group in a relation of its own** is a child of the kind `rows`, one row for each row of the group:

```json
{"children": {"garden_leaf": {"kind": "rows", "owner": "visit_no", "id": "leaf_no", "order": "pos", "group": "leaves"}},
 "fields": {"leafColour": {"child": "garden_leaf", "key": ["colour"]}, "leafWidth": {"child": "garden_leaf", "key": ["width"]}}}
```

* The name of the child is the name under which the site inventory lists its relation in `relations`, with the same owner column. With any other name the form is `STORAGE_MISMATCH` at this site.
* `owner` is the column that holds the number of the record, `id` the key of the row, `order` its position. The `key` of a field of the group is the name of one column.
* The engine writes `order`: 1, 2, 3 in the order of the page. Positions that still ascend stay as they are; otherwise all rows of the new revision are numbered again from 1, and earlier revisions keep theirs. Name `order` whenever the relation has a position column. Without it the rows are read by `id`, and the column gets its default. No question can stand for `owner`, `id` or `order`.
* A row that was added and left empty is stored as a row without values.

**Records of the first structured forms.** Earlier CARLOS releases wrote a complete row in the relation of the original form, and a ledger row that names their own package. This engine registers its release in `native_form_release` in the transaction of each save, so a ledger row whose manifest is not there was written by an earlier engine or by an import. It pins no release: the record opens with the installed form that reads the source, like every other row, also when no policy names that manifest under `opens`. It counts with its source and never as a missing release. The order of its revisions still comes from the ledger.

**The day of creation.** A new row gets the day on which its window was opened in the column of `record.created`, because the original pages show that day and it is the day of the visit, also when the save comes after midnight. A column that holds the time as well gets the moment of the save. When a question shows the same column (`item`), its answer decides: a chosen date is stored, and a date that was removed stays removed. If the column cannot be empty, such a save is refused with `CANNOT_BE_EMPTY` for this question. A later revision never changes the day. A date question over a column that also holds the time shows the day; the time stays until somebody chooses another day, which then has no time.

**The moment of the last change.** With `"set": "revision"` the column of `record.edited` gets the moment of every save, also when a question shows it (`item`). Only a date that the clinician has changed in the same window is stored instead.

**A mark that is taken away** is no question that nobody has answered, and "no answer" is something else than No: it follows the rules `unset` and `cleared`, also when `no` is given. With the codec `flagText` it is stored as the word `no`; without `no` it follows the rule `cleared` of its field: the row goes away (`remove`, usual in a child relation), an empty text (`blank`) or NULL (`null`). A relation in which no such form is possible is refused when the form is activated.

**Columns without a question** (`storage.columns`) are set by the server: with `"set": "create"` once, with `"set": "revision"` by every save. The longest text of such a value has to be visible in the package, because nobody could shorten it on the page: a text from the chart or from an answer needs `slice`, as in `{"slice": [{"fact": "patient.fullName"}, 0, 60]}`, or the compiler refuses it. The compiler does not know the columns of a site, so it hands this length to the installation (`FixedColumn.longest`): the form is not available at a site whose column is shorter. A number of somebody needs no `slice` and cannot have one (`FixedColumn.isWhole`): it is written completely, or the column of this site is too short for it and gets none, also in place of an older one, and the clinician is told. Such a column is a copy for lists, searches and reports of the clinic. It may hold a shortened text, and it is never read back as an answer: what the record says is in its questions. So the page needs no notice when a name was shortened there. Only the backend `mapped` has such columns; a continued form writes nothing into its source. A character that the column cannot hold becomes `?`, as in every copy that nobody can edit; beside a number of somebody it leaves the column empty as well. When the value of the second kind depends on chart information that cannot be read, the column keeps what the record that is continued has. One box of a page often stands for several columns, for example one date for three findings. Such columns are questions and not `columns`: each one is a question that cannot be edited, with a locked calculation that takes the shared box when its own finding or the box was changed and else `{"stored": …}` of itself. So dates of an old record that differ from each other stay as they are, and the page can say that they differ.

**Nothing that is stored is hidden.** A stored value has no visible place if its column has no question, its question belongs to another shape of the source, or the control of its question is `hidden`. A `value` on the page that shows exactly the answer is a visible place as well. Such a value is listed with the record when it holds something: it is not NULL or blank and differs from the `default` that the package declares for it. A package gives a column without a question its label and default under `storage.retained`, and a hidden question its default under `layout.controls.<id>`, for example `false` for a tick box that every old record holds as 0. A column that the save sets by itself (`storage.columns`), for example a copy of the patient's name, is listed too: among the `details` under the name of the column, unless `storage.retained` names it. A constant in `storage.columns` is its own default. The package chooses the list:

| `group` in `storage.retained[]`, or in `layout.controls.<id>` with the control `hidden` | Listed |
|---|---|
| `answers`, also when the key is missing | On the page, in history, in the export and on paper |
| `details` | Folded on the page, in history and in the export, but not on paper |

`details` is only for a value that the original never printed and that nobody could type: a copy of patient, clinic, clinician or technical details. A letter that leaves the clinic does not carry them. A value that somebody could have typed is one of the `answers`. A report prints a value of either group in its own place when it names it.

A column that the package does not name at all is in `answers` under its own name.

**The page of the last save.** `storage.record.page` names the column that keeps it and the code of each page: `{"column": "last_page", "codes": {"page-1": "pg1", "page-2": "pg2"}}`. Every revision writes the code of the page it was saved on. The record then opens on the page of the address, of the entry or address alias, of the stored code, in this order. When none of them names a page, `record.page` is `null`, on the server and on the page: `navigation.initial` then decides, and without a rule the form opens on its first page. Blanks around a code and slashes behind it are ignored, because earlier programs have stored both. A code that names no page is not changed until the next save. The page is no answer: turning it does not change the record, and it is not listed. When a condition has to read the stored code, for example to choose the presentation of an old record, `"item"` names a question for it that nobody can edit and that has no field of its own. It has the stored code of the opened revision, also one that names no page, and it is not listed as a change either. Only a table with such a column knows the page: a record of any other form, also of every form without a table of its own, opens on the page of the address or the entry, else on the first page that the package names.

**A list in one column.** Some old records hold a whole list as JSON text in one of their own columns. A child of the kind `list` reads it as the rows of a repeating group: `{"kind": "list", "column": "drugs", "group": "medicines", "at": "drugs"}`, with the fields `{"child": "medicines", "key": ["what"]}`. `at` names the property that holds the list when the stored text is an object; a text that is the list itself is read too. Each question of the group names one property and takes text. A property without a question is listed with its row, and the other properties of an object around the list with the record. When the page or an operation needs one of those, `"beside": {"<linkId>": "<property>"}` names a question for it, for example the exact number of the clinician who saved the list. The question takes text, is in no repeating group, cannot be edited and has no field. It has the stored characters (`"0123"` stays `0123`), and no answer when the text is the bare list or has no such property. Only the old record itself has this answer: its continuation has its own author and page, and lists the old value like one without a question. An empty column or an empty list means no rows. A property that is itself an object or a list is shown as it is stored. A text that is not such a list is never read in part: the whole text is listed, the group is unavailable and the record cannot be edited. Nothing writes such a column, so the kind needs the backend `continued`, and the column has no other purpose.

A package names a source key. The key of a relation that already exists is its table name, because the migration registers every form table of the site under that name; the inventory refuses a second key for rows that a source already has, and says which key to use. The relation and its identifying columns come from `native_form_source`, are checked against `information_schema`, and only then quoted. A column name from a package is used only if the granted relation has a column with exactly that name.

## Lists of saved forms

The chart column, ChartSpace, the list of forms, the timeline, the history of one form and the REST service read the same history. What it does not show, and whether it says so:

| Not in the list | What the user reads |
|---|---|
| Records of a form for which the user lacks the right, and records that only their author may see | Nothing, as in the original pages. Two places say it, because they would otherwise answer a question wrongly: `form.earlier@1`, and with it the growth charts; and the appointment pages, see below |
| Records under another number of a merged patient, when that chart is closed to the user | One sentence, without the number and without the name of a form, and only when the user could read them in the open chart. `form.recorded@1` and the opening of the latest record leave them out without a word |
| Records that could not be read now | A sentence with the name of the form, or without a name when nobody knows which forms are missing |
| Older relations, while the inventory of the site cannot be read. Nobody knows then which of them are restricted | A sentence |
| A relation that the site does not have | A sentence when the site registered it, an installed form needs it or somebody asks for it. The administration report names every one |
| A relation that the inventory has as `suppressed`, while no installed form opens it, and one that it has as `direct`, while the clinic does not have it in its own list of forms | Nothing. The administration report names it |
| Relations that are neither in the inventory nor in the clinic's list of forms, and rows without a valid patient number | Nothing. CARLOS does not find them |

**Merged patients.** Records under an earlier number are listed with that number, because a record can only be opened with its own. The REST service (`forms/{number}/completedEncounterForms`) gives the latest record of each form for every number, with the number in `demographicNo`. Its own right `_newCasemgmt.forms` counts for each number too.

**Appointment pages.** They tell for each form of `appt_formTbl` whether the patient has it: "Yes" for a record that the user may see, also under an earlier number; "No" only when there is none; otherwise "Not known" with the reason. So a user who may see none of the records learns that some exist, but not whose or how many.

A record whose package is missing is listed with a warning. Its answers cannot be read until the package is there.

**Order.** Forms are ordered by the day and time of their last change, those without a date last. A wrong clock at that time gives a wrong place. The latest record of a form is found for each number of a merged patient on its own. The chart shortcut compares the current records using their own timestamps. A superseded record with a later date stays in history after its successor. It is the last revision that was saved; for a user who may see only the own records, and for older records without that information, it is the one with the latest date. The sources are read one after the other, so a form that is saved at that moment can be missing until the list is read again.

**Requisitions.** A form can declare with `badge` that it waits for a report. The chart column (`*name*`) and ChartSpace mark the latest record while no report is linked to it. When this cannot be read, or the user may not read it, they say so in words. No mark means that a report is linked, or that the form does not wait for one. The operation of the mark has the output `linked`. When it has the input `linkedOnly`, the package has to set it to `true`, and the compiler refuses the package otherwise: a list of all reports ends at its limit, and a linked report behind the newest ones would be missed. A form that also offers the reports that are not linked uses a second operation for that. The other lists have no marks. A form that cannot be opened has its warning and no mark.

**Attachments.** A letter, fax or message stores only the number of an attached record and not its form. Therefore the records of only one form of a site can be attached, and two packages that both ask for it are in conflict.

## HTTP

All routes are extensionless page addresses, declared on the classes of `form/engine/web`. Reads need `_form` r and `_demographic` r for the patient, saves `_form` w, plus the package's own restrictions. A package with another [`right`](README.md) has that one in the place of `_form`.

| Route | Method | Purpose |
|---|---|---|
| `form/native` | GET | `form`, `demographic_no`, `formId` (absent or `0`: new or latest by capture mode; `new`; `latest`; `latestOrNew`; a number), `entry`, `page`, `view` (`edit`, `print`, `history`), `appointmentNo`, declared parameters |
| `form/nativeSave` | POST JSON | Save. Also timed saves |
| `form/nativeDraft` | POST JSON | Keep or discard a draft |
| `form/nativeInvoke` | POST JSON | Read, lookup or confirmed write operation |
| `form/nativeWindow` | POST JSON | `token`, `open`: the page is still open, or was closed |
| `form/nativeReport` | POST JSON | `report`, `selection` (absent: what the report prints when nobody chooses; one id, or several with a comma between them), and `record` or `token` with the changes. For a corrected copy send only a saved record, report, optional selection and the target digest in `printCorrection` from the page data. PDF of a saved record, or of unsaved answers when the report allows it. The response is `application/pdf`. The page shows it only when it is whole, from `%PDF-` to `%%EOF` |
| `form/nativeAsset` | GET | `manifest`, `path`. Immutable, only an asset of an approved package, only for a signed-in user with the right of this form, r |
| `form/nativeExport` | GET | One saved record as FHIR R4 QuestionnaireResponse JSON that names the exact Questionnaire version. The stored zero of a box to tick (control `checkbox`, `radio` or `hidden`) means "not ticked" and never "no": the item has no answer, and what is stored is in the extension `stored-value`. A question with yes and no keeps `valueBoolean` false |
| `form/nativeHistory` | GET | History list of one form and patient |
| `form/nativeHandlers` | GET | Administration report (`_admin` or `_admin.eform` … read) |
| `form/nativeHandlersExport` | GET | The same report as a CSV file, with the same rights and the same choice of lines |

Opening, saving, printing, exporting, a refused access and a missing handler are audited with form id, record and outcome, never with answers. Requests with duplicate parameters or an unknown record are refused. All pages use one content security policy: scripts and styles from this server only, no inline script or handler.

Original addresses are matched by `aliases.paths` before any original page runs. A GET is redirected to `form/native` with its parameters. A POST comes from a window that was open when the package was installed, and is refused with an explanation. Only an address that the policy grants to the package is matched, because it could belong to a page that CARLOS still serves.

### Page data

`form.jsp` renders the CARLOS chrome and one `<script type="application/json" id="native-form-data">`:

```json
{"contract": 1,
 "form": {"id": "", "edition": "", "release": "", "title": "", "language": "en", "manifest": "", "entry": ""},
 "record": {"id": null, "isNew": true, "isReadOnly": false, "isLatest": true, "created": null, "edited": null, "author": null, "origin": "carlos", "page": null, "firstRelease": "1.0.0"},
 "editor": {"token": null, "readingToken": null},
 "urls": {"save": "", "draft": "", "invoke": "", "window": "", "report": "", "asset": "", "history": "", "form": ""},
 "questions": {"linkId": {"type": "text", "text": "", "page": "page-1", "group": null, "options": [{"code": "", "display": ""}], "required": false, "readOnly": false, "maxLength": 255}},
 "groups": {"linkId": {"text": "", "page": "page-1", "items": [], "min": 0, "max": 50}},
 "layout": {}, "behaviour": {}, "plots": {}, "reports": {"id": {"title": "", "shows": "saved", "selections": [{"id": "", "label": ""}]}},
 "answers": {"values": {"linkId": ["VALUE", "text"]}, "rows": {"group": [{"key": "1", "values": {}}]}},
 "initial": {"linkId": ["VALUE", "prefilled, not yet saved"]},
 "waiting": {"linkId": "page-1, or empty when it has to be confirmed"},
 "outdated": [{"item": "linkId", "row": null}], "unavailable": ["linkId whose table or column does not exist at this site"], "unreadable": ["linkId whose stored text is damaged"],
 "storedTexts": {"linkId of a date": "1/6/2026, as the record holds it with a month or day of one digit"},
 "facts": {}, "results": {"operation": {"state": "ok", "rows": []}}, "parameters": {},
 "links": {"name": {"url": "", "width": 800, "height": 600}}, "denied": ["name of an operation"],
 "chartRefresh": [{"item": "", "label": "", "stored": "", "chart": "", "answer": ["VALUE", ""]}],
 "undisplayed": [{"label": "", "text": "", "group": "answers"}],
 "notices": [{"severity": "info", "text": "", "url": null}],
 "draft": {"set": {}, "rows": {}, "saved": "2026-01-31T09:30:00", "page": "page-1", "isOlder": false, "notice": null}, "messages": {}, "clinic": {"today": "2026-01-31", "now": "2026-01-31T09:30:00-05:00", "timeZone": "America/Toronto"}}
```

`behaviour` is the package's behaviour without effects and operation bindings that only the server uses. Of `prefill` it has the constants with which every new record begins (without `when`, and with `"record": "always"`), as `{"item", "value"}`: a button that replaces answers does not count them. An operation has `"writes": true` when it changes the chart: after a lost answer the page cannot say that nothing has changed, and repeats it only with the same receipt. The `unavailable` of every operation is there too: the page shows these words of the package before the reason that the server gives for a refused write, and before that of a read whose request failed as a whole. `denied` lists the writes for which this user lacks a privilege; the page does not offer a button whose command carries one out. Only facts that a browser expression mentions are included. A failed or denied operation has its state and no rows. `record.firstRelease` is the release that saved the first revision of the record, for a new record the release of the package itself. It is `null` for a record that the earlier program began, and the key is absent when the first revision could not be read; then every condition that uses `savedBefore` is unavailable.

A command that needs a saved record for its link says `saved`: the page then asks for a save first. A read-only view (`view=history`) without `formId` is refused.

### Save

```json
{"token": "", "receipt": "uuid of this attempt, repeated on retry", "submission": "save", "page": "page-1",
 "set": {"linkId": "text", "flag": true, "cleared": null},
 "rows": {"group": [{"key": "1", "set": {}}, {"key": "new-1", "set": {"linkId": "text"}}]},
 "accepted": ["check id"], "refresh": ["linkId whose chart value was accepted"], "timed": false, "keepDraft": false}
```

`rows` holds the complete ordered list of keys of each changed group; a missing key removes that row. `refresh` names what was accepted of the chart values that this window was offered. The server stores the value that it offered, also when the chart has changed since; the next opening offers the newer one. An offer can be accepted again after another answer was saved in the same window. A new record likewise stores the chart values that its window showed, also when the chart has changed since, and the next opening offers the newer ones of `chartRefresh`. Only this and a command that assigns the question change a read-only answer. Answers that nobody can type and that one step of a command takes from a row of an operation loaded at the opening (`Behaviour.lookups()`) are accepted only when one row that the server has read itself gives all of them. It compares only those that this window has changed, and leaves out an accepted chart value beside them. When the operation could not be read (`FAILED`), nothing is compared, so that the form can be saved; a second try of the page gives the server its rows. Without the right to read it (`DENIED`), every such change is refused. `set` holds only what was typed after an accepted value. A value in `set` wins, also when it is the recorded one: the clinician typed it over the accepted value. The body of `form/nativeReport` for unsaved answers has the same field; a request for a saved record is refused when it has one. `keepDraft` is true while the clinician has not decided about an offered draft. Response:

```json
{"record": {}, "token": "next token or null", "then": "stay", "rowKeys": {"group": ["7", "8"]}, "waiting": {"linkId": ""},
 "effects": [{"id": "", "message": "", "state": "done"}, {"id": "", "message": "", "state": "waiting", "on": ["saveExit"], "items": ["linkId"]}],
 "assigned": {"linkId": ["VALUE", "17"]}, "outdated": [{"item": "linkId", "row": null}], "results": {"operation": {"state": "ok", "rows": [], "message": null}},
 "hasDraft": false, "links": {"name": {"url": "", "width": 800, "height": 600}}, "notices": [],
 "stored": {"values": {"linkId": ["VALUE", "false"]}, "rows": {"group": [{"key": "7", "values": {}}]}}, "untouched": [{"item": "linkId", "row": null}]}
```

`stored` holds the answers that the record has and the page does not show: one that has another form there than it was sent, such as the No that a tick box of an old table holds for an answer that nobody gave, and one that the server has calculated, copied or cleared although the request does not contain it, also in a row. The page shows them and goes on with them, so that a check, a calculation and the next save read what the record says.

`untouched` names the places of `stored` whose answer is still, or again, the one of the opening, also where only its column has another form of it. The page takes these as the answers of the opening too. Every other one, such as a result that only the server could calculate, is a change since the opening for a check with `"scope": "edited"`, on the server and on the page.

An entry of `effects` has a `message`: what it is called for the clinician, its `label` or its questions. The `id` never appears in a sentence.

`outdated` lists every result of the saved record that does not belong to the answers beside it, in the form of the page data and with the stored key of its row. The page marks exactly these as not recalculated: the server can have calculated one that the page could not.

`results` holds the operations that the server has read again because this save has changed what they read. The page puts them in the place of the earlier results, also one that failed, and calculates again what is made of them.

`hasDraft` is true when this window still has a draft after the save: an offered one that the clinician has not decided about, or one that a confirmed repeat has left.

`assigned` holds the answers that effects of this save have assigned, as they are stored now; the page takes them as saved answers. `links` replaces the links of the page: it is what the page would have after opening the saved record, for this user and at this moment. What they need from the chart is what the window has read last; nothing is read again for them. So a step `open` after `submit` can name the record that was just saved.

`rowKeys` holds the complete ordered keys of every repeating group after the save. Refusal: `{"error": {"code": "stale", "message": "", "items": [{"item": "linkId", "message": ""}], "confirm": [{"id": "", "message": ""}]}}` with 400 `invalid`, 403 `denied`, 409 `stale` or `conflict`, 422 `check`, 500 `uncertain`, 503 `unavailable`. The browser repeats a request that got no answer or a status of 500 and above, except 503, with the same receipt. Only an answer that was given after a look at the receipt decides about the first attempt: when the repeat is refused with 403 or 503, or by something that stands before the forms, the request stays unconfirmed and keeps its receipt. Requests carry the `CSRF-TOKEN` header.

### The window that opened a form

After a confirmed save the page sends the window that opened it the event `carlos:form-saved` with `detail: {"form": "", "record": "", "demographicNo": ""}`: the id of the form, the number of the saved record and the patient. A timed save sends it only when it made the first record. A page that shows a list of records, such as a bill, can listen and read its list again; the page of the form does not know who listens. The event goes only to an opener of the same origin; a closed one, or one that shows another site by now, gets nothing and nothing is said about it. It says that a save was confirmed, not that the listener may trust the numbers for access: a page that reads something again asks the server with its own rights.
