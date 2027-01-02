# ChartSpace design

[Configure your chart](configuration.md) · [Build a widget](widgets.md) · [MVC standard](../architecture/mvc.md) · [Test patients](README.md#test-patients)

ChartSpace is an opt-in chart shell. A **layout** describes where boxes and header items go. A **block** has a fixed clinical role such as Labs. A **widget** is an instance of a registered type with its own settings. A provider can put two Latest result widgets side by side. They can show different measurements without adding endpoints or changing the JSP.

## How a chart opens

```mermaid
flowchart TD
    Entry[IncomingEncounter] --> Choice{Route and provider preference}
    Choice --> Legacy[Legacy eChart]
    Choice --> Live[ViewChartSpaceController]
    Live --> Check[Patient and program checks]
    Check --> Layout[ChartSpaceLayoutService]
    Template[ViewChartSpaceTemplateController] --> Layout
    Layout --> Model[ChartSpaceViewModelAssembler]
    Model --> JSP[chartSpace.jsp with csPage]
    JSP --> Shell[chartspace.js]
    Shell -->|Live| Block[ChartSpaceBlockController]
    Block --> Resolver[Block loader or validated widget type]
    Resolver --> DTO[Block DTO and status]
    Shell -->|Live| Notes[Legacy notes frame]
    Shell -->|Template| Sample[Invented rows and placeholders]
    Shell --> Editor[Layout editor]
    Editor --> Write[ChartSpaceLayoutController]
    Write --> Validate[Layout service and validator]
    Validate -->|Check| Preview[Current chart window]
    Validate -->|Save or reset| Store[Provider or clinic storage]
```

The two page actions share a renderer. The **live** path checks the patient, resolves the program for this window, resolves a layout and issues widget definition keys. The **template** path reads the provider's layout and clinic options and constructs an invented patient. It has no live chart, patient links, external toolbar or writable notes frame. The template may still save preferences.

## Code map

Paths below start in the [Java package](../../src/main/java/io/github/carlos_emr/carlos/chartspace/), [browser modules](../../src/main/webapp/js/chartspace/) and [JSP](../../src/main/webapp/WEB-INF/jsp/chartspace/chartSpace.jsp).

| Change | Start here | Contract to keep |
| --- | --- | --- |
| Entry and exit | `ChartViewRoute`, `ViewChartSpaceController` | Preserve appointment, encounter and signed window context. Keep `chartView=legacy` on the explicit return link. |
| Page composition | `ChartSpaceViewModelAssembler`, `ChartSpaceViewModel` | One request attribute `csPage`. Shared display fields plus a live `chart` or a `sample`. EL renders the model. No persistence or service lookup in the JSP. |
| Header | `ChartSpaceHeaderItem`, `ChartSpaceHeaderViewModelAssembler`, `chartspace-header.js` | Send the selected patient fields as text and optional links. Additional fields require an authorized request. Keep sample values in `ChartSpaceSamplePatient`. |
| Configuration | `ChartSpaceLayoutService`, `ChartSpaceLayoutValidator`, `ChartSpacePreset` | The server validates version 2, resolves precedence and owns writes. See [configuration](configuration.md#which-layout-wins). |
| Browser editing | `chartspace-editor.js`, `chartspace-edit.js`, `chartspace-layout.js` | Keep HTTP calls, layout transformations and display decisions separate. Reuse the same transformations for drag and keyboard controls. |
| Boxes | `ChartSpaceBlockResolver`, `ChartSpaceWidgetResolver`, `chartspace-widgets.js`, `chartspace-block-fetch.js` | Independent loaders, shared batching, explicit results and per-instance keys. See [widgets](widgets.md). |
| Notes and search | `chartspace-notes.js`, `chartspace-search.js`, `chartspace-note-hits.js`, `ChartSpaceNoteSearchLoader` | Preserve the legacy save and sign workflow. Keep queries out of URLs. |
| Sizing and accessibility | [chartspace.css](../../src/main/webapp/css/chartspace.css), `chartspace.js`, `chartspace-tip.js` | Fit the columns, retain keyboard focus, announce status and keep disclosures within the viewport. |

## HTTP contracts

All suffixes follow the application's `encounter/chartspace` address. Each handler names its own address, and one object of it serves all requests (see [Web pages](../web-pages.md)). The class names are descriptive. The layout schema version does not form part of the filename.

| Suffix | HTTP | Inputs and result |
| --- | --- | --- |
| Base | GET, HEAD | `demographicNo` and encounter context. Returns the shell. |
| `HeaderItems` | GET, HEAD | `_pref w`, `demographicNo`, `chartContext` and comma-separated `headerItems`. Returns only requested known patient header fields as JSON. |
| `/template` | GET, HEAD | `_pref w`. `sample` accepts `none`, `some` (default), `lots`. `from` accepts `preferences` (default) or `echart`. |
| `/block` | GET, HEAD | Patient, `chartContext`, one `id`, and `keys` for a widget. |
| `/blocks` | GET, HEAD | The same with comma-separated `ids` (up to 64 distinct IDs). Returns `blocks` keyed by instance or block ID. |
| `/widgetOptionsMeasurements`, `/widgetOptionsEforms` | GET, HEAD | `_pref w`. Value/label pairs. Form IDs are numbers and measurement codes are strings. |
| `/noteSearch` | POST | Read-only. Patient, `chartContext`, `q` and optionally `fresh=1`. Returns total and up to 50 hits. The legacy note-domain check also applies. |
| `/layoutCheck`, `/layoutSave`, `/layoutPreset`, `/layoutReset` | POST | `_pref w`. Check a layout, save the provider's own, choose a preset, or go back to the clinic's layout. The session identifies the provider. |
| `/layoutClinicSave`, `/layoutClinicReset` | POST | `_admin w`. Save or remove the clinic's layout. |
| `/photo` | POST multipart | Patient checks and `_edoc w`. JPEG, PNG or WebP up to 10 MiB, subject to the server upload limit. The receipt has `id` and `description`. |

`ChartSpaceRequestValidator` checks the session, demographic number, `_eChart r`, `_demographic r`, record access and applicable program domain on chart requests. A block or widget must also satisfy the legacy module gate and its own data privileges. A signed `chartContext` keeps each window's program independent. The server resolves it for reads needing a program. Visible controls and cache hits never grant access.

## From a box to clinical data

1. The initial shell contains configuration and selected header data. `chartspace-block-fetch.js` groups independent reads and the shell refreshes changed boxes separately. A failed loader in a batch leaves the other answers usable.
2. A widget ID such as `w1` describes placement. Its definition key covers type and validated settings. Titles do not change a read. A request carries pairs such as `w1:<key>`. The resolver checks definitions issued to this session, then the saved layout. A definition is revalidated before use.
3. Each load receives the checked user and patient and, when needed, the program. Standard lists return `RowBlockDto`. Allergies, medications and preventions have specialized DTOs. The block response keeps `status` and rows at the top level. A widget also echoes its read definition. The browser checks the definition before displaying results and ignores old replies.
4. Keep `OK`, `EMPTY`, `NO_ACCESS`, `CHANGED` and `ERROR` distinct. `CHANGED` means the definition could not be resolved. Reload before relying on that box. `incomplete` marks a partial list even when usable rows exist. A failed request, denied read or partial result must never imply a clean clinical history.

## DTOs and Caffeine

Use records for fixed response shapes. The header uses `Value(text, href)`. Widget choices, block batches, layout replies, note hits and photo receipts expose only their declared fields. A dynamic map is appropriate for ID-indexed entries and validated type-specific settings. A JSP receives formatted page state. Persistent entities stay behind the response boundary.

| Cached value | Key and limit | Freshness rule |
| --- | --- | --- |
| Searchable note snapshots in `ChartSpaceNoteSearchLoader` | Typed key with provider, patient, roles, user name, program, email permission, formatting, facility ID and group-note setting. Weight budget of 16 million characters across charts. | 30 seconds after write. `fresh=1` removes that patient's entries on this server. The next search reloads. Locked notes and inaccessible email are excluded at load. |
| HL7 service date in `LabBlockLoader.LegacyLabReads` | HL7 segment ID, at most 20,000 entries | One hour after write. A correction has a new segment ID. Cache a successful parse as epoch milliseconds. On a miss with no parsed date use the stored date and retry next time. |

Both caches are local to a running JVM. The request checks run on every call. Search results may lag a recent change on another node until expiry. Neither cache holds live entities, mutable dates, HTTP sessions, layout decisions or the result of an access check. Keep patient-specific responses out of shared HTTP caches. The per-session widget definitions and recent photo upload IDs serve separate purposes.

## Edits, failure and recovery

- A provider preview uses `POST encounter/chartspace/layoutCheck` with exactly one of `layout` or `preset`. The response has `layout`, `checked` and `widgetKeys`. The chart window holds the preview for that patient. The editor queues writes and ignores superseded responses. Separate windows have no shared editing lock.
- A successful save, preset selection or reset returns the effective `layout`, `source` and `customised`. A provider override can still win after a clinic write. An invalid request returns an error. The editor must keep failed edits visible and avoid claiming a save.
- A malformed saved layout can fall back to a lower priority. A partially usable layout can still display valid boxes. When widget definitions or settings would be lost the page warns, and an ordinary save to that affected scope is refused. Explicit reset or preset replacement is a deliberate discard. See [recovery steps](configuration.md#recover-a-layout).
- The legacy editor saves encounter text. Optional Markdown formatting is a display choice. HTML encoding protects the rendering context and does not convert stored notes to HTML. See [eChart preferences](../echart-display-preferences.md).
- A photo choice carries `X-ChartSpace-Upload`. The session tracks the last 64 IDs and refuses a replay. Older clients without an ID remain compatible. This guard is session-local. After an interrupted response check Photo and Documents before trying again.

## Implementation and review plan for [#7156](https://github.com/carlos-emr/carlos/pull/7156)

| Step | Implementation | Acceptance check |
| --- | --- | --- |
| 1. Establish boundaries | Follow the [billing MVC pattern](../architecture/mvc.md) and keep the existing addresses. | Serve each address with a fresh page object. Reject incorrect HTTP methods and unauthorized scope. |
| 2. Move the page | Switch live and template actions and the JSP to `csPage` together. | Render both through Tomcat. Check localized identity, header-only JSON, sample isolation and notes-frame URLs. |
| 3. Protect preferences | Separate validation, resolution, preview and transactional writes. | Round-trip provider and clinic settings. Reject lossy widget changes. Test explicit reset and precedence. |
| 4. Isolate widget behavior | Derive editor choices from the server catalogue and browser factories. | Check two instances, a reused ID in another window, refresh, unavailable scripts, singletons and samples. |
| 5. Verify clinical boundaries | Preserve DTO field names and types, bound Caffeine caches, keep the photo replay key stable. | Exercise restricted, empty, changed, failed and partial results, expiry, exact patient invalidation and upload replay. |
| 6. Verify release | Run [focused tests](widgets.md#verify-the-change), check the test inventory, coverage evidence, resources, CI and review threads. | Use synthetic histories and compare legacy entry and return. Record remaining gaps on the PR before sign-off. |

This refactor needs no new table, second web framework or replacement note editor. A new specialty should first try a layout composed of existing widgets.
