# Configurable native forms implementation and acceptance plan

**Scope.** Retain the CARLOS chart, existing session, chart permissions, patient and appointment context, names, bookmarks, print destinations and history. The two public form repositories contain separately versioned data. No patient record goes in either repository. No package can install controller code, supply an executable expression or specify a SQL query. eForms are excluded.

The [capability review](capabilities.md) covers 55 registered destinations plus six direct workflows. The [dependency audit](dependencies.md) traces 108 original JSP sources. Format-1 package grants (reviewed locally and installed into a generation `policy.json`) supersede the retired format-2 qualification catalogue. The earlier isolated Rourke 2009 Ontario pilot used a separate application build and database (its standalone scripts were retired when `form/engine` replaced the prototype). No removal has passed the full clinical acceptance process.

## Release 2026.08

The [FHIR Questionnaire contract](standards.md) defines the input identities, types, constraints and required CARLOS screen extension. The [specification index](specifications.md) lists each package’s required features, examples and gaps. The [visual review](visual-review.md) distinguishes stock CARLOS, OSCAR 19 and the FHIR candidate. Require matching screens for every page, state and supported viewport before retirement unless a specific correction has been reviewed.

## Six design changes

| Requirement | Implementation | What to verify |
|---|---|---|
| Correct historical meaning | Resolve the exact native table, patient and row through NativeFormLedger. Select by form, edition and full manifest digest. For a source-specific layout, validate the historical bindings with the same typed adapter. | Read the original OSCAR 19 build 5036 Walk instruction with five chair stands, current CARLOS and an archived release. Continue an imported assessment without rewriting the source or changing the meaning of the questions. |
| Reusable MVC | The Struts view gate, saved-form redisplay and formname action delegate to NativeFormController. NativeFormAdapter separates storage, permissions, version checks and operation capabilities from NativeFormPageAssembler, the JSP and common browser modules. | Add Falls through catalogue and package data alone. Prove different persistence models with Rourke 2017 and BC-AR 2020. Check alias, old direct URL, read-only, save, print, close and error paths. |
| Safe retries | The server issues an opaque editor identity bound to the authenticated account, provider, patient, source, approved release and opening fingerprint. The same patient lock protects the append, children, extension notes, release record and receipt. Reauthorize on replay. | Send the same request twice and recover the same saved ID. Alter a field or mode and receive a conflict. Exercise concurrent tabs, a failed child insert, a lost response, permissions revoked between requests and a fresh service instance. No duplicate revision. |
| Independently trusted delivery | A host-owned catalogue outside the package root binds reviewed full manifest digests, storage families, ordered routes, class and native table. File inventories, sizes, hashes, JSON keys, types, user controls, images and typed column mappings are checked. No activation step. | Alter one asset, replace a self-consistent manifest, remove a required directory, insert executable files or register the wrong storage family. Fail visibly without a write. |
| Configurable layout and behavior | The package supplies the ordered layout, bounded grid dimensions, labels by stable resource key, tab and keyboard behavior, prompts, field semantics, images and workflow parameters. Reusable components use HTML5 and the CARLOS shared head with Bootstrap 5.3.8 and Font Awesome 6.7.2. Static scripts have integrity checks. | Compare matched windows at two sizes, keyboard order, focus, navigation, field changes and printed output. Preserve known spelling and punctuation differences by source. Document every intentional correction. |
| Stable open windows | A structured window retains the exact reviewed definition across replacement. A missing opening after restart fails with a conflict unless its durable receipt proves a completed operation. An older compatible JSP may finish when the session records that it opened before installation. | Test a live install with two windows, including replay. Drain old Rourke 2017 windows before an upgrade. Its earlier writer cannot distinguish untouched defaults or preserve both immunization notes, so a pre-installation post must be refused instead of losing data. |

## Persistence

Spring supplies a transaction-scoped Jakarta `EntityManager` backed by Hibernate. The [form entities](../../src/main/java/io/github/carlos_emr/carlos/form/model/nativeforms) map the existing inventory, release, revision, answer, draft, ledger and delivery tables. The [store](../../src/main/java/io/github/carlos_emr/carlos/form/engine/store) uses the caller’s read-committed transaction for a save. The inventory reserves frozen-source identifiers in a short, separate transaction, so a rollback can leave a gap.

Use typed queries for the mapped data. The entity manager also runs parameterized native queries for physical columns that vary by site or province, MariaDB metadata, row locks and atomic upserts. In particular, replacing a draft tests its previous timestamp in the same statement that writes the new answers. A scalar query checks the result in the database because an upsert can report an affected row even when it kept the original draft.

The MariaDB integration tests use the CARLOS Hibernate dialect and Spring transaction manager. Independent SQL assertions compare physical rows with the expected values. The offline backup checker runs separately with the MariaDB driver while the application is stopped.

## Manual saves and interrupted connections

The shared editor sends the usual form fields to `/form/formname` with `X-Native-Manual: 1`. The submit event runs after browser validation so the CARLOS request guard can attach the current token. A cancelled submission sends nothing. The request preserves the original form encoding for multiline text. Preview, autosave, dedicated controllers and older pages keep their existing request contracts.

After a commit or exact replay, the action returns a JSON receipt for the chart, revision and command. Save uses the existing local forward and reloads the saved revision. Save and Exit uses the shared encounter completion handler. A blocked close leaves the saved revision number and a close button. Only a matching receipt allows the editor to complete the operation.

If an answer changes after the manual request starts, the installed editor keeps the later entries visible in a warning outside the submitted form. It refreshes the originating chart for the same patient and keeps the window open, including after Save and Exit. The editor identity has been used. Open the saved revision from the chart and reconcile the later entries there. In the original 2017 and 2020 Rourke editors, a later entry remains editable against the confirmed revision. In either case, the chart link opens the confirmed answers.

If the connection fails or the response is unexpected, the open tab retains the entries and warns the clinician to check the chart. Automatic saving pauses. The editor never retries automatically. Retrying the same operation with the same editor can recover a committed revision through the ledger. A changed operation cannot reuse its receipt. Test both a request that never arrived and a committed request whose reply never reached the browser. Verify that the second case creates one revision and no duplicate child records.

The draft lives in the open form. Closing, reloading or losing the tab can discard unconfirmed entries. There is no cross-chart draft cache.

After a confirmed autosave or Save and Print, Reload opens the saved revision. The editor replaces the current history entry with the standard CARLOS form link, chart number, revision and optional appointment. No answers or editor tokens go into history. A preview or an unconfirmed request leaves the current address unchanged. If the browser rejects the address update, the editor displays the save confirmation and directs the clinician to reopen the saved form from the chart.

A confirmed Save and Print clears the warning from a previous interrupted Save, even when PDF generation fails. Edits made while printing stay on the screen and still trigger the unsaved changes warning.

In the original CARLOS writer, Save, Update and autosave must return a positive record ID before the action records an add or update, returns a success receipt, or redirects to the saved form. The retired `saveFormLetter` command has no writer. It returns the existing failure result without recording a change. These checks leave read-only graph and print requests unchanged.

## Vascular Tracker examination details

On Vascular Tracker, the examination dates and comments describe the group. Opening an examination section makes these four shared fields available on an editable worksheet, even with diabetes and peripheral vascular disease clear. The results still depend on their diagnoses. Changing a shared date updates that group's date columns. Changing only a comment preserves the dates. An unrelated edit must preserve any differences between the original member values. Saving an inactive group must never create a measurement for it.

### Vascular Tracker save and recovery

The configured worksheet posts to the existing Struts action with the manual save header. A validation error keeps the same editor open for correction. A conflict or an unconfirmed response keeps the draft visible and prevents a second submission. Compare it with the latest chart revision before proceeding. For an accepted Save, reopen the returned revision. For Save and Exit, transfer the reference only if the patient and captured encounter editor still match. Otherwise show the reference for copying. A change made while the request was in flight must remain available for review.

## Package ownership and expression language

Each directory has one manifest and one primary definition. A release includes the complete inventory of approved JSON, PNG, PDF and rights files. Change the release identifier and manifest when any clinical rule, label, layout, help document or calculation changes. Retain the old bytes before deploying. Never infer a new historical interpretation from current HTML, free text, timestamps or a matching table name.

| Package material | Shared runtime |
|---|---|
| Ordered pages and nodes, headings, labels, grids, bindings, mirrors, visits, options, checks, ranges, images and print geometry | Strict Java and browser parsers, escaped DOM construction, accessible buttons and dialogs, explicit read-only state, keyboard support and printing |
| Presentation paths, message keys and bounded layout hints | CARLOS message bundles and scoped styles. New forms do not need form-ID selectors or English text matching. |
| Named actions and workflow metadata for dates, conversions, chart imports, measurements, dependent details, navigation and reports | Approved reusable components and typed server services. Values and operations are validated before storage. Every endpoint stays under host control. |
| Completion expressions, explicit integer scoring weights and score button | A bounded JSON Logic interpreter and a score component. Evaluate on the displayed record and re-evaluate during an authorized save. Existing scores never recalculate merely because a record was opened. |
| Historical layouts, note coverage, flags, native storage inventory and source hashes | Typed readers and writers retain exact row IDs and native field names. The inventory is evidence. Only host code chooses a table, column, permission or external effect. |

The initial profile follows the data format of [JSON Logic](https://jsonlogic.com/operations.html). It uses [HL7 Structured Data Capture](https://hl7.org/fhir/uv/sdc/en/expressions.html) as guidance for separating display, calculation and validation. CARLOS already uses HAPI FHIR, but an OSCAR form row is not a QuestionnaireResponse and these packages make no FHIR conformance claim. [CEL](https://cel.dev/overview/cel-overview) is another option if a future project requires a general typed expression language. The smaller profile keeps both implementations testable with the same versioned fixture.

Falls History and Risk Assessment share this rule in `assets/rules.json`.

```json
{
  "format": 1,
  "language": "json-logic",
  "completionWhen": { "===": [ { "var": "action" }, "saveExit" ] }
}
```

This determines when to check completeness. It cannot override record ownership, required field types, conflicts or chart permissions. Prompt thresholds live in the definition. The profile accepts boolean and string constants, action and single field references, strict same-type equality and inequality, boolean negation, conjunction, disjunction and three-argument boolean conditionals. Scope is limited to the action and declared controls. Missing flags evaluate as false, missing text as an empty string. Rendering never writes those defaults to the original row.

Maximum depth is 12, total node count 128, arguments per conjunction or disjunction 32 and literal length 256 UTF-16 units. Reject duplicate JSON keys, unknown fields, unsupported operations, type coercion, indirection and invalid branches even when unreachable. The [shared fixture](../../src/test/resources/native-forms/expressions.json) runs against both interpreters (superseding the earlier retired `completion-rules.json` fixture). The score component independently verifies group membership, weights, capacity and the configured result. Clinical arithmetic and unit conversions must specify rounding, allowed ranges and missing-value handling before a new operation is accepted.

Use CARLOS JavaScript for shared components. For new behavior, inventory the source gesture, preconditions, values, focus and side effects. Describe the behavior in the form specification and add a component only if existing operations cannot express it. Add fixtures for success, invalid data, first load and historical reopen. Avoid per-form script includes, raw markup, inline event handlers, new global libraries and dynamic code execution. A native interaction with incomplete semantics stays on the previous handler until resolved.

### Calendar and other shared components

A form declares a **date**, its historical spelling and whichever date affordances it uses. It never refers to Flatpickr, a library path or a JavaScript function. This excerpt uses the year-first spelling and locks typing while keeping the calendar, clear button and double-click shortcut.

```json
{
  "fields": {
    "review": {"page": 1, "type": "text", "valueType": "date", "dateFormat": "yyyy/mm/dd", "minYear": 1900, "maxYear": 3100, "readOnly": true, "doubleClick": "toggle-today"}
  },
  "pages": [{"label": "Review", "items": [
    {"kind": "field", "key": "review"},
    {"kind": "icon", "icon": "calendar", "target": "review"},
    {"kind": "icon", "icon": "clear", "target": "review"}
  ]}]
}
```

Use the existing default day-first spelling for a field stored as day/month/year. A field can declare `doubleClick: "toggle-today"` to clear a populated date or fill a blank one. Use `doubleClick: "set-today"` where a double click always sets the clinic date, including when the field already contains a date. A text box locked against typing can still expose a configured calendar. A read-only chart, locked dependency or historical viewer cannot change it. The package can narrow storage bounds. A contradictory range fails when opening the form.

The [date picker module](../../src/main/webapp/js/native-form/date-picker.js) owns calendar interaction, language selection, local-day handling, selection, cancellation, validation and cleanup. Both field editing and measurement observation dates use it. Only the CARLOS host loads [Flatpickr 4.6.13](../../src/main/webapp/library/flatpickr/flatpickr.min.js), the same local distribution as billing. The JSP pins script and stylesheet hashes. It loads the matching bundled locale for French, Portuguese, Polish or Spanish and otherwise uses the English calendar. This does not translate the clinical text. No remote resource, legacy calendar shim or package script is required.

The dialog keeps a temporary ISO day separate from the picker. An invalid typed day stays visible for correction. The picker cannot roll it into a different month on blur. Confirm converts the day through the original field convention. Cancel, Escape and an unavailable picker leave the previous value and the submission patch alone. The measurement endpoint independently rejects missing, repeated and impossible dates before saving. A date copied from an existing observation does not create another measurement by itself.

Use the same boundary for other features. A specification names a supported capability and references validated fields and parameters. The shared view creates the button or dialog, the component manages focus and events, the change tracker records only intentional edits and the adapter enforces the clinical operation on the server. Reuse this for unit conversions, measurement history, imports, scored groups, calendar arithmetic, dependent controls and print selection. New semantics need a versioned contract and tests for the inherited behavior, error paths, user cancellation and historical values. Do not attach per-form script files to an installation.

## Installation, historical access and rollback

1. Back up the database, the XML archive if configured, the configuration and all historical package trees. Use the same CARLOS build and matching schema contracts throughout. Apply the normal database migration, including `V1.0.59.100__native_form_ledger.sql`. This adds receipt and note storage without rewriting existing clinical rows. The active checks require transactional storage for the parent, patient, ledger and writable child tables. Resolve a nontransactional source with a rehearsed migration before enabling writes.
2. Confirm the native ledger migration has run on the target database. Check both `native_form_ledger` and `native_form_note` before enabling traffic. The package-only preflight cannot examine database state. Select the reviewed data revisions. Copy each authorized release directory to its own child of an absolute, read-only directory. Supply `carlos.forms.root` and `carlos.forms.catalog` as JVM properties or the corresponding `structured_forms_root` and `structured_forms_catalog` CARLOS settings. Keep the catalogue independently administered, outside that directory. The bundled format 2 policy keeps Walk, Internet Access and Treatment Preference optional. It pins the same active releases and permits the same archives as the qualification catalogue. Walk uses the unmarked presentation for records with no verified source. A site using structured forms should list every installed dependency as required in its external policy so a restart cannot mistake a missing package for an optional installation.
3. Authorize only the releases the site uses. Run the packaging checks below. For each prior digest still referenced by history, retain the exact directory at `<root>.archive/<manifest-sha256>/<package-id>` and include that digest in the approved list. Check every distinct release pinned by the ledger against live or archived bytes. Preflight of the current stage alone cannot prove archived dependencies.
4. During OSCAR copy, verify the source application, province and schema, patient, table, exact row ID, ownership, fields, flags, notes and all related keys. Use the host import service's `bindImported` operation only with evidence verified in the same transaction. Resolve collisions before publishing. A separate provenance record is sufficient. Never rewrite the old clinical row to tag it. Use an origin-specific `unmarked` default only for a verified homogeneous population. A neutral history layout can instead identify the uncertainty without assigning a source to the row. The qualification example assumes all *remaining* unmarked Walk rows came from CARLOS after OSCAR rows have been explicitly linked. Remove that default on a mixed or unknown installation. Ambiguous meaning must generate an explicit failure.
5. Drain incompatible windows, publish the directories and policy together, run chart smoke tests and verify monitoring and archive writes. Save operations remain within CARLOS's normal authentication and CSRF filters. Optional XML copies run after database commit. Verify archive failures and reconcile missing copies separately. A file write is outside the SQL transaction.
6. Where a package predates its replacement, roll back the host, catalogue and data together only after demonstrating that the previous reader can still show every newly written field. Keep the ledger, child records, notes and historical release bytes. Restore a compatible reader before allowing any fallback that would hide supplemental answers. Never discard a clinician's newly entered data as part of a code rollback.

Use format 2 for new site catalogues. Require an `active` digest per route from that route’s `manifests`. Verify archive restore separately. An older manifest in the list is eligible only for its recorded historical release. External format 1 policies remain readable for v1 packages. To open a pre-profile archive, upgrade the policy to format 2 and pin a distinct active v1 release first.

The [OSCAR 19 history trial](import-validation.md) covers format 8 with carlos-ctl 1.5.5 for Rourke 2017, BC-AR 2020 and Personal Invoice on both provincial profiles. A full automated import still needs evidence-driven provenance binding, exact historical inventory, site-specific conflict recovery and a clinic-scale rehearsal. The module does not override the existing importer when it refuses an unsafe source. Any future v2 schema remains out of scope for 2026.08; existing stores stay authoritative.

### Select a historical layout

A workflow can declare an alternate under `sourceSpecificHistory`. Give each layout a unique identifier made from letters, digits, underscores and hyphens. Reserve `numeric` for the legacy numeric guides. For example, the patient SF-36 declares `"unmarked": "assets/history-unmarked.json"`. The package also supplies `assets/presentation-unmarked.json` and `assets/questionnaire-unmarked.json`. The alternate Questionnaire has its own canonical URL and carries the layout in its rendering-critical extension. When geometry differs, supply `assets/geometry-unmarked.json` alongside the primary geometry. Pin every file in the manifest. The host verifies the identity, attachments, controls and geometry before selection. A matching filename alone cannot choose a chart edition.

| Patient SF-36 record | Prompt and storage |
|---|---|
| New record using 1.2.2 | Question 5 asks about emotional problems, as in OSCAR 19 Stable 2026. The first save records the current edition. |
| Existing row without evidence of the original wording | The neutral layout identifies the two possible prompts. All 204 bindings, including the flags and comments for question 5, remain in place. A continuation retains the neutral edition. |
| Row with a recorded manifest and edition | Open the exact approved release, including earlier versions with the repeated physical-health question. Never infer a new interpretation from the answer. |

The unconfigured patient JSP has no package ledger of its own. It distinguishes new visits from saved forms and warns about uncertain wording on reopen. Caregiver SF-36 has a separate table and keeps its own question 5. For the risk assessment, the reference applications use different recall periods. Preserve CARLOS wording pending clinical review.

### Retain form wording and repair historical reprints

The qualification catalogue pins 181 manifests for 60 destinations. All 60 current packages declare [specification v1](standards.md#carlos-specification-v1). Preserve all 121 earlier manifests and complete package directories with their original bytes, including the immediate predecessors in [general forms](https://github.com/carlos-emr/carlos-forms/tree/498fc28b62308728c7a2eb1c3cd44cf84f239e11) and [Rourke](https://github.com/carlos-emr/carlos-forms-rourke/tree/f378051e3a089d064546fdc60ddf5675036e72ce). The v1 release changes only package metadata. The table highlights seven destinations with earlier clinical wording or print corrections. Keep the listed versions and every earlier release referenced by the ledger.

| Destination | Current | Retain alongside earlier versions |
|---|---|---|
| [2minwalk](https://github.com/carlos-emr/carlos-forms/tree/91456a4c82d50e72df1510c2b43bac44818415e5/2minwalk) | 1.2.3 | [1.2.2](https://github.com/carlos-emr/carlos-forms/tree/498fc28b62308728c7a2eb1c3cd44cf84f239e11/2minwalk), [1.2.1](https://github.com/carlos-emr/carlos-forms/tree/60788065007c5ce4a567eacc3a894728f1352a3b/2minwalk) |
| [home-fast](https://github.com/carlos-emr/carlos-forms/tree/91456a4c82d50e72df1510c2b43bac44818415e5/home-fast) | 1.2.3 | [1.2.2](https://github.com/carlos-emr/carlos-forms/tree/498fc28b62308728c7a2eb1c3cd44cf84f239e11/home-fast), [1.2.1](https://github.com/carlos-emr/carlos-forms/tree/60788065007c5ce4a567eacc3a894728f1352a3b/home-fast) |
| [internet-access](https://github.com/carlos-emr/carlos-forms/tree/91456a4c82d50e72df1510c2b43bac44818415e5/internet-access) | 1.2.3 | [1.2.2](https://github.com/carlos-emr/carlos-forms/tree/498fc28b62308728c7a2eb1c3cd44cf84f239e11/internet-access), [1.2.1](https://github.com/carlos-emr/carlos-forms/tree/60788065007c5ce4a567eacc3a894728f1352a3b/internet-access) |
| [mmse](https://github.com/carlos-emr/carlos-forms/tree/91456a4c82d50e72df1510c2b43bac44818415e5/mmse) | 1.2.2 | [1.2.1](https://github.com/carlos-emr/carlos-forms/tree/498fc28b62308728c7a2eb1c3cd44cf84f239e11/mmse), [1.2.0](https://github.com/carlos-emr/carlos-forms/tree/60788065007c5ce4a567eacc3a894728f1352a3b/mmse) |
| [risk-assessment](https://github.com/carlos-emr/carlos-forms/tree/91456a4c82d50e72df1510c2b43bac44818415e5/risk-assessment) | 1.2.3 | [1.2.2](https://github.com/carlos-emr/carlos-forms/tree/498fc28b62308728c7a2eb1c3cd44cf84f239e11/risk-assessment), [1.2.1](https://github.com/carlos-emr/carlos-forms/tree/60788065007c5ce4a567eacc3a894728f1352a3b/risk-assessment) |
| [rourke-2017](https://github.com/carlos-emr/carlos-forms-rourke/tree/6eaf92d4b97bdfc32ecc1fd0df931f6353db48a2/rourke-2017) | 2.2.2 | [2.2.1](https://github.com/carlos-emr/carlos-forms-rourke/tree/f378051e3a089d064546fdc60ddf5675036e72ce/rourke-2017), [2.2.0](https://github.com/carlos-emr/carlos-forms-rourke/tree/29d9db1f065d4521e1e1a799f37873a1b73aba03/rourke-2017) |
| [rourke-2020](https://github.com/carlos-emr/carlos-forms-rourke/tree/6eaf92d4b97bdfc32ecc1fd0df931f6353db48a2/rourke-2020) | 2.0.2 | [2.0.1](https://github.com/carlos-emr/carlos-forms-rourke/tree/f378051e3a089d064546fdc60ddf5675036e72ce/rourke-2020), [2.0.0](https://github.com/carlos-emr/carlos-forms-rourke/tree/29d9db1f065d4521e1e1a799f37873a1b73aba03/rourke-2020) |

An unmarked Walk, HOME FAST or Risk Assessment visit cannot establish which instructions were given. Show the neutral description supplied by the package until an exact origin is known. A marked one-month Risk Assessment must retain that period. Exercise both histories, unknown origin and a missing archived package before promotion. Confirm the restored MMSE registration steps and the Internet Access location text box.

The 2017 parent table lacks two later immunization columns. The legacy and installed editors share the existing supplemental note table, keyed to patient and exact visit. Keep it with the visit, choice and ledger tables during backup and recovery. An older editor window that never showed a stored note cannot clear or replace it. Reopen that visit. An absent field retains the prior text. A current editor can deliberately clear it. A submitted note requires transactional storage. A failed child insert must leave the original revision as the latest visit.

When reprinting Rourke 2017 releases 2.0.4, 2.1.0 and 2.2.0 or Rourke 2020 release 2.0.0, install the verified print target as well. For this build those targets are 2017 release 2.2.2 and 2020 release 2.0.2. Previously corrected 2.2.1 and 2.0.1 visits continue to use their own verified reports. CARLOS verifies the exact digest, route, answer bindings, artwork and print predicates. Only the reviewed print layout may change. The PDF records both manifest digests. The saved visit, its source package, prior PDFs and revision ledger stay unchanged. If the required layout is missing, restore that exact release. The chart remains readable and the report request must fail visibly. A different active release cannot substitute for it.

Review the full list of answers without printed positions. An expandable **Not Discussed** list counts saved selections with that meaning. Other answers, conflicts and unknown historical selections remain prominent. Verify both the direct print and export paths. Review existing issued PDFs against the chart when a misplaced mark might affect interpretation. The fallback prints all 56 note fields per edition on the selected guides’ continuation sheets. The 2017 module keeps its two later immunization notes on the primary sheets and prints the other 54 on continuations.

For the separate Rourke 2009 pilot, restore the dump to an isolated MariaDB instance under the original database name. A differently named database changed 1,233 qualifiers in the stored view definition and correctly failed the digest check. The Ontario same-name recovery matched all 6,228 physical and 6,135 projected cells, five ledger entries and 13 expected write refusals. Verify the registered view definition and grants again before application startup. These were database recovery checks only.

### Retain the BC Newborn release history

For [BC Newborn 1.2.1](https://github.com/carlos-emr/carlos-forms/tree/be43212e16174d39886c6dc24d1c2e43bfbd05f4), preserve each complete [1.2.0 directory](https://github.com/carlos-emr/carlos-forms/tree/f2973b5a5c52a0d88a008787bf1929f4453bb5ca) under its own manifest digest in the archive. Follow the [BC Newborn checks](release-2026.08.md#bc-newborn-121) for both editions. Confirm that the earlier visit still uses the old caption and that a new visit uses the corrected caption.

For the current definitions, install [BC Newborn 1.2.4](https://github.com/carlos-emr/carlos-forms/tree/91456a4c82d50e72df1510c2b43bac44818415e5/bc-newborn) and [BC Newborn 2008 1.2.6](https://github.com/carlos-emr/carlos-forms/tree/91456a4c82d50e72df1510c2b43bac44818415e5/bc-newborn-2008). Retain 1.2.0 through 1.2.3 for the earlier edition and 1.2.0 through 1.2.5 for 2008. This includes [the preceding releases](https://github.com/carlos-emr/carlos-forms/tree/6252007b1486955679c16587f1ad622b33416b16). Each of the ten earlier versions needs its own complete package under its original manifest digest.

Use the [Stable comparison register](stable-2026-differences.md) when verifying the threshold at exactly 100, the Apgar rubric, the two RM/RN signatures and the older suction caption. Display unmarked imports with their current edition. Keep marked revisions on their recorded package. Never infer the original rubric, a new score or a signer identity from a caption change. The two Public Health Nurse referrals and dates on the 2008 discharge sheets retain their own independent answers.

### Check changes during a save

With synthetic records, hold a successful response, change a measurement and then release the response. Try Save, Save and Exit and a timed save. Confirm the revision in SQL and the chart, reload the saved URL and check the appointment context. A confirmed revision covers only the submitted values. When a later edit cannot follow that save, the editor must keep the newer value visible, warn before leaving and avoid closing or navigating away. Verify the warning for script-driven changes with and without an input event. A retry after a lost response must never append the same revision twice.

### Verify earlier Questionnaire releases

Some saved records refer to Questionnaires that predate the version algorithm extension and the local answer coding systems. For these records, start with the **recorded manifest digest**. Restore the corresponding package bytes from the approved repository. The following revisions supplied the historical bytes for the compatibility checks.

| Package | Release | Source revision | SHA-256 of manifest.json |
| --- | --- | --- | --- |
| rourke-2017 | 2.1.0 | [578c98dd11](https://github.com/carlos-emr/carlos-forms-rourke/tree/578c98dd110613eedf19889565e9bbffc3d5c118/rourke-2017) | `d006832ebdc966fb29c3737cb08126af6cebd6dba5510c9bdba82ebb50850137` |
| bc-ar-2020 | 0.4.1 | [6ec8062a41](https://github.com/carlos-emr/carlos-forms/tree/6ec8062a4126a315576095e9843d246b0a726fb2/bc-ar-2020) | `851c9371c6f6f51149405425a1114aaba9aa4762cee5c8e9b470a1496245c283` |
| bc-ar-2020 | 0.4.0 | [9b72705caf](https://github.com/carlos-emr/carlos-forms/tree/9b72705caf654ce7159c7a1bcec86db0338ee550/bc-ar-2020) | `4e11935f64538c7ea985beba7239370e221248d3b6f2e2a14e4f90b5e92a833d` |

Keep the original files byte for byte. Adding metadata to an archived Questionnaire would invalidate its digest. The compatibility path requires a historical digest approved for that route and distinct from the format 2 active pin. It verifies the manifest and every listed asset before interpreting the inline layout. The historical reader checks the rendering requirement, form identity, bindings, answers and agreement with the original form definition. Discovery and new chart opens continue to use the standard reader.

For each ledger entry, open the chart and print its saved revision. Verify the release, patient, source ID, controls, report and notes. On a disposable copy, repeat with a missing archive, different digest and changed asset. Each must produce an explicit failure. Check that a new draft still opens with the configured active release. Retain the original reader and database until the complete site inventory passes.

### Clinical checks before rollout

For historical forms, check an answer longer than its text box. Use the keyboard to reach the end in the original control and in any repeated copy. Confirm that typing cannot change the value. Browser printing must include both ends of the answer. The print copy must disappear when printing ends. Check the saved row again after closing the window.

| Workflow | Exercise | Required result |
| --- | --- | --- |
| Rh Immune Globulin | Open the parent record and injection history with given, refused, ineligible and externally completed events. Include a zero dose and a record with no product details. | Preserve the status. An ineligible event shows the recorded provider, location, lot, product, dosage and reason. A neutral provider label avoids suggesting the injection was administered. Missing values stay absent. |
| BC antenatal, 2007 and 2012 | Create a draft from a partial date or an impossible leap day. Edit another field and try to save. | The date stays visible. The draft explains how to correct it. Saving requires a valid date or explicitly clearing the optional field. Editing the form leaves the chart unchanged. Reopening imported rows retains their original values. |
| WCB | Type in a counted text area and click or tap Save once. Try keyboard navigation and releasing a press off the button. | The original action receives the first activation. Leaving the button cancels it. Field limits and validation still apply. Use a local test fixture with external claims disabled. |
| WCB history | Open a report with stored clinical information and Form Needed off. Compare the chart link with a billing link for a service that requires a report. Test disclosure, printing and restoring the view. Repeat for earlier duration, return-to-work date, limitations and rehabilitation answers behind inactive controls. | The billing link opens the report immediately. Show saved details exposes stored answers hidden by the original conditions. No checkbox, fee, clinical value or claim changes, and no submit is issued. |
| CHF history | Undo a dose edit and try Save and Save and Exit with one unrelated change. Test both an existing dose and an empty entry. Cancel, then explicitly keep the displayed values and reopen. | Cancel focuses the first unresolved dose and sends nothing. Confirming preserves the exact entries. A failed attempt still requires review on retry. |
| Vascular Tracker | Test an empty billing history, an undated match and an unavailable lookup with active prescriptions. Cancel a submission, invalidate a control and retry after a submission error. | A failed lookup shows a warning and preserves medications. Empty history remains distinct from a failed lookup. An unsuccessful submit leaves changes editable and protected. Retry sends one copy of the latest patch. |
| CHF | At each visit choose a conflicting dose option, review the warning and enter a verified dose manually. Print before and after the correction. | The menu applies neither disputed strength. The unresolved choice prompts review. Only recorded doses appear as clinical answers, and resolving a different visit leaves the first warning in place. |

The historical 2009 trial (retired when `form/engine` replaced the initial prototype) exercised its four historical links, growth chart shortcut and wrapped notes. Keep provincial source-only values and unresolved labels available to the reviewer. A detached trial does not grant clinical release approval.

## Reproduce the qualification stage

Run with Java 25 after packaging. Set `FORMS` and `ROURKE` to the two authoring repositories. Set `MEDIA` to the private source root containing `<id>/media/` for each form that needs files. Keep these sources and the resulting ZIPs in authorized storage. No CARLOS media tree is needed. These examples use synthetic qualification data. Review each proposed permission before applying it locally.

```sh
set -eu
stage=$(mktemp -d)
TOOLKIT="$stage/toolkit"
python3 scripts/native-forms/pack.py toolkit "$TOOLKIT"
python3 "$FORMS/conversion/tools/assemble.py" "$FORMS" "$TOOLKIT" "$stage/general" --sources "$MEDIA" --review-grants
python3 "$ROURKE/conversion/tools/assemble.py" "$ROURKE" "$TOOLKIT" "$stage/rourke" --sources "$MEDIA" --review-grants
python3 scripts/native-forms/pack.py check "$stage/general"/*.zip "$stage/rourke"/*.zip
mkdir "$stage/packages"
for archive in "$stage/general"/*.zip "$stage/rourke"/*.zip; do
    unzip -q "$archive" -d "$stage/packages/$(basename "$archive" .zip)"
done
lib=$(echo target/carlos-*/WEB-INF/lib)
java -cp "target/classes:$lib/*" io.github.carlos_emr.carlos.form.engine.catalog.VerifyFormsMain check "$stage/packages"/*
node --test scripts/native-form-integrity.test.js scripts/native-form-expression.test.js scripts/native-form-model.test.js scripts/native-form-runtime.test.js
python3 -m unittest discover -s scripts/native-forms -p 'test_*.py'
```

After reviewing `grants-for-review.json`, preview installation on the qualification site. Repeat for the Rourke directory.

```sh
carlos-ctl forms install --dry-run --grants "$stage/general/grants-for-review.json" "$stage/general"/*.zip
```

Preflight must reject a staged directory that is missing, unapproved, duplicated or extra. Keep all other forms on the existing routes. The 99 routes cover 60 workflows, including current and historical BC-AR editions. BPMH, Vascular Tracker, Rh Immune Globulin and BC WCB use dedicated adapters for chart operations. Their data packages still define the controls and presentation. See the [release trials](release-2026.08.md) before selecting data for a particular province.

## Remaining migration order

1. Recheck all existing candidates against the release build after any renderer, database, workflow or package change. Keep the approved release for every historical pin. Inspect stored selections separately from visible suggestions. Record page-level screenshot differences, clinical rule oracles, complete side effects and all native report destinations.
2. Qualify the older Rourke editions by source layout, including both historical layouts in the original unnumbered form. Keep its directory name `rourke-2000` and label **Rourke**. Do not substitute a current visit grid for unknown or older flag layouts. Rourke 2020 has no native OSCAR 19.5036 source route.
3. Complete clinical verification by storage and interaction requirements. Use the [individual acceptance checks](capabilities.md) for obstetric and newborn records, general assessments, growth charts, chart lookups, lab presets, letters and billing. Preserve the different provincial layouts. Missing tables, unsupported column widths, ambiguous terminology and absent third-party actions need specific evidence before use.
4. Repeat the original CARLOS, supported OSCAR and candidate journeys per form, including actual button order, popups, keyboard interaction, printing, history, data changes and recovery. Require actual database comparisons, independent clinical acceptance, backup and rollback tests. Retire only the superseded implementation once all consumers have passed with its old code removed. Preserve the route, historical assets, data reader, migration tests and auditability.
