# Build and configure a ChartSpace widget

[Configure the page](configuration.md) · [Design, routes and caches](design.md) · [Java sources](../../src/main/java/io/github/carlos_emr/carlos/chartspace/) · [Browser sources](../../src/main/webapp/js/chartspace/)

## Choose the smallest change

| Need | Approach |
| --- | --- |
| Another measurement, group of readings or set of eForms | Use **Add a widget** in the [layout editor](configuration.md#add-and-configure-a-widget). No code or deployment is needed. |
| A specialty starting layout | Try a clinic layout first. For a shipped preset, add it to `ChartSpacePreset`, localize the label and test the preset with missing clinic choices. |
| Several instances with different data settings | Implement `ChartSpaceWidgetType` and pair it with a browser factory. |
| One fixed clinical list such as Labs | Use a `ChartSpaceBlockLoader`, the block resolver and the appropriate renderer. Register a standard list in `chartspace-rows.js` and supply the title, sample rows and legacy mapping. |
| More header fields or links | Add a `ChartSpaceHeaderItem`, a selected value in `ChartSpaceHeaderViewModelAssembler` for patient data, an invented sample and the matching header UI and labels. |

## Worked example — two Latest result boxes

A clinic with ECG and ECHO measurement types can configure two independent widgets. Open the template editor, add **Latest result** twice, choose a different measurement each time and place both in the right column. The corresponding **fragment** of a version 2 layout looks like this. Merge these entries into the existing `right` and `widgets` fields, using free IDs. The [complete example](configuration.md#copy-and-import-layouts) shows the rest of the document.

```json
{
  "right": ["w1", "w2", "allergies"],
  "widgets": {
    "w1": { "type": "latestResult", "title": "ECG", "settings": { "mtype": "ECG" } },
    "w2": { "type": "latestResult", "title": "Echo", "settings": { "mtype": "ECHO" } }
  }
}
```

- `latestResult` is a **type ID**. Both instances use the same Spring bean and browser factory.
- `w1` and `w2` are **instance IDs** within this layout. Their positions belong to the region arrays. Styling belongs in `boxes` under the same ID.
- `mtype` determines which reading to fetch. Renaming the heading cannot change the measurement. Choose codes from the clinic's picker.
- The server issues a **definition key** for each validated type and settings combination. Keys and patient values stay out of the saved configuration. A second window can reuse `w1` without changing what the first box reads.

### Built-in settings

| Type ID | Settings | Picker | Behavior |
| --- | --- | --- | --- |
| `latestResult` | `{"mtype":"ECG"}` | One measurement | One latest reading, with comments and a measurement history link when available |
| `findings` | `{"mtypes":["ECG","ECHO"]}` | Multiple measurements, up to 20 | Latest readings from the configured types |
| `links` | `{"eforms":[12,34]}` | Multiple active eForms, up to 40 | Integer form IDs, checked again when used |
| `photos` | `{}` | None | One Photo box. The plural ID is retained for existing layouts. |
| `ocean` | `{}` | None | One toolbar, subject to clinic and provider configuration |

Version 2 supports up to 40 widgets. Instance IDs match `w[1-9][0-9]{0,5}`. Keep titles short, with a limit of 40 characters. The input and normalized document must fit 32,768 Java string units and the stored JSON must fit 65,535 UTF-8 bytes. Keep settings small. An explicit header must include `name`, `dob` and `editLayout`.

## Implement a new type

Trace [LatestResultWidgetType](../../src/main/java/io/github/carlos_emr/carlos/chartspace/LatestResultWidgetType.java) and [its browser registration](../../src/main/webapp/js/chartspace/chartspace-widgets.js) together. For a similar widget, copy only the parts that differ from your existing loaders.

### 1. Define the server contract

Create a Spring `@Component` in the ChartSpace package implementing [ChartSpaceWidgetType](../../src/main/java/io/github/carlos_emr/carlos/chartspace/ChartSpaceWidgetType.java). Inject the services it reads. Leave request and patient state out of the bean.

| Method | What to supply |
| --- | --- |
| `typeId()` | A stable unique ID matching `[a-z][A-Za-z0-9]{0,39}`. Duplicate and malformed registrations fail at startup. |
| `cleanSettings(JsonNode)` | Validate types, bounds and clinic choices. Return an immutable map of allowed values or `Optional.empty()`. Limit lookups as well as accepted items. Use `Map.of()` for a type with no settings. |
| `defaultTitle(settings)` | A useful plain-text fallback. Preserve existing custom titles. Use `formerDefaultTitles()` when retiring an old default. |
| `onePerLayout()` | Return true only for a singleton such as Photo or Ocean. Repeatable widgets default to false. |
| `recordBlockId()` | The block whose records the widget reads, so the same legacy module gate applies. Latest result uses `MeasurementBlockLoader.BLOCK_ID`. |
| `needsProgram()` | Return true if records depend on the chart program. Use the resolved program from the context. |
| `load(context, settings)` | Check the relevant privilege for the current patient. Read using the checked settings and return a `ChartSpaceBlockData` result. |

For Latest result, `cleanSettings` requires a known string measurement code of at most 50 characters. `load` checks `_measurement r`, reads through `MeasurementReadingLoader` and returns `RowBlockDto`. Missing data produces `EMPTY`. Denied access produces `NO_ACCESS`. Propagate a failed read so the box shows an error. Use `incomplete` for a partial response when the loader can identify it.

`ChartSpaceLayoutValidator` discovers the ordered Spring beans. Its registry is shared with the resolver and page assembler. Do not create another server list of types. Keep layout settings declarative. Never store patient results, markup, arbitrary queries or executable URLs in them.

### 2. Register the browser behavior

In `chartspace-widgets.js` the existing Latest result entry is one line.

```js
['latestResult', row('measurements', 'mtype', false)]
```

The arguments identify the options list, settings field and whether choices are multiple. `row` supplies the standard `cs.rowBlock(id)` factory, builds settings and refreshes measurement widgets with the Measurements box. Use `row('measurements', 'mtypes', true)` for multiple codes or `row('eforms', 'eforms', true)` for numeric form IDs.

For a genuinely new picker, extend `ChartSpaceWidgetOptionsController` and its tests. Return value/label DTOs without exposing persistence objects. Add picker behavior only if the current single- or multiple-choice controls cannot express the setting.

For a custom renderer implement `create(cs, id, options, refresh, refit)`. Follow [the standard row block](../../src/main/webapp/js/chartspace/chartspace-rows.js) for `id`, `batchable`, `load`, `toViewModel` and `render`. Use `refreshWith` for dependent data, `available(options)` for a deployment requirement and `settings(picked)` for submitted choices. Use `external` only for a toolbar that supplies its own content, such as Ocean. A clinical widget must participate in the normal definition checks. Load a separate script before the shell in the JSP only when its implementation needs one.

### 3. Make it discoverable and safe to preview

- Add `chartspace.edit.widget` plus the type ID with its first letter capitalized, for example `chartspace.edit.widgetLatestResult`, in `src/main/resources/oscarResources_{en,es,fr,pl,pt_BR}.properties`. The page catalogue carries the localized label and singleton flag.
- The picker offers the intersection of the server catalogue and the browser factories, subject to availability and existing singletons. A missing renderer shows a warning and leaves other boxes running.
- `chartspace-samples.js` supplies invented rows for ordinary widgets. Add a dedicated sample for a different DTO. Check all three sample sizes. Prevent live links, photo writes, chart reads and external scripts in the template.
- Keep clinical values as text. Use the standard row renderer where possible. If a new clinical read seems expensive, measure first and review [cache boundaries](design.md#dtos-and-caffeine).

## Verify the change

From the repository root with the project JDK, Maven and Node toolchains, run the focused checks.

```sh
mvn test -Dtest='*ChartSpace*Test,*WidgetType*Test,*BlockLoader*Test,MutatorActionGetRejectionContractUnitTest' -Dgroups=
node --test scripts/chartspace-*.test.js
bash scripts/check-i18n-properties.sh
python3 scripts/lint/check-encoder-null-safety.py
```

| Test area | Cases |
| --- | --- |
| [Java tests](../../src/test/java/io/github/carlos_emr/carlos/chartspace/) | Type discovery, invalid settings, duplicate singletons, missing clinic resources, provider and clinic writes, denied reads, empty rows, sample JSP and live JSP |
| [Editor](../../scripts/chartspace-editor.test.js) and [shell](../../scripts/chartspace-shell.test.js) | Option shape, add/remove, repeated type, missing factory, preview and discard, delayed replies, batching and refresh |
| Browser with [synthetic histories](README.md#test-patients) | Try keyboard and pointer controls, long text, an empty history, a failed read and the legacy return link. Open two windows with different settings for the same widget ID. Refresh both. |

For a configured local CARLOS instance with synthetic data, `node scripts/chartspace-playwright-checks.js` exercises the running chart. A skipped login is not a pass. Update the [coverage evidence](../testing/coverage-floor-policy.md) and release case inventory when the relevant source or test set changes.
