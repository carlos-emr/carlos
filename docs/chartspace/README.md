# ChartSpace mockup and test patients (#4349)

ChartSpace is the configurable chart view being built to replace the legacy eChart. For now it
must look like the legacy encounter page (coloured box headers, dense one-line rows, three
columns, history boxes over the notes). The work is building a **configuration engine** without
knowing yet what each clinic or specialty will configure.

## The mockup

`chartspace-mockup.html` is a working Bootstrap 5 mockup of the whole idea with sample data. Open
it in a browser from a checkout; it loads the application's own Bootstrap 5.3.8 from
`src/main/webapp/library`. The mockup has no server code and no real patient data; every name is
`FAKE-`.

What it demonstrates, and where each piece stands in the real page:

| Idea | Mockup | Real ChartSpace page |
|------|--------|----------------------|
| Legacy look: header colours, column order, one-line rows | Yes | Yes (`css/chartspace.css`) |
| Three columns at every width but a phone, legacy font and row height (12px Arial, 18px rows) | Yes | Yes |
| Fit columns to the screen: each side column shares the window height among its boxes (every box with rows gets one, then one more in turn), so the last box is on screen without scrolling; taller windows show more rows | Yes, with a switch | Yes, always on wider than a phone |
| "6 of 18 ▾" in the header (the button that opens the box) and a faded last row, so a box that is showing everything looks different from one that isn't, without an extra row | Yes | Yes |
| Expand a box on hover (overlays the boxes below, widens toward the centre), with a provider setting to turn it off. In the mockup a box opens only from its title bar (or the "6 of 18 ▾" count) and stays open while the pointer is over it, so the rows are free for their own hover | Yes | Yes, but from anywhere on the box: Preferences > eChart > "Expand ChartSpace Boxes on Hover" |
| An open box stays inside the window: down when it fits, otherwise moved up just enough (never above the patient bar), and capped at the rows the window can hold with the rest scrolling inside it; the "More boxes" drawer opens upwards at the bottom of a column | Yes | Yes: boxes (`chartspace.js placeOpen`), and "More boxes", which opens upwards when little room is left below it and more is above, and scrolls inside what the window leaves it (`chartspace.js placeDrawer`) |
| Sizes as variables (`--cs-visible-rows`, `--cs-row-h`, column widths, open-box width, hover delay) | Yes, with sliders | Column widths and the area above the notes are the layout's `sizes`: while editing, drag the handle on a side column's inner edge (10 to 40 percent; the notes keep at least 30) or the one under the boxes above the notes (0 to 60 rows; 0 closes it), or type them in "Page sizes", which also sets how many boxes sit side by side there (1 to 4). The handles take the arrow keys, and Delete puts back the preset's size. Up to 12 boxes go above the notes; with a height set, each line of them shares it (`ChartSpacePageSizes`, `chartspace.js fitTop`). The encounter notes shrink as that area grows, but never below 300px (about seven lines of note text with the editor's buttons): the area is held to what leaves them that on the window in use (`chartspace.js topRoom`), and the handle and the number stop there. "Page sizes" also switches each side column on or off (`leftColumn`/`rightColumn: false`): a column that is off is never shown and takes no width, and its boxes wait in More boxes, in their places, until it is on again (More boxes moves to the left column, or above the notes, when the right one is off). A column that is on but empty gives its width to the notes, except while the layout is edited, when it stays as a place to drop a box |
| Each box shown, always shown, tucked away or off; moved between columns and reordered by dragging its title bar (or a "More boxes" chip) to either side column or the history boxes, or onto "More boxes" to tuck it; the ⚙ dialog does the same from the keyboard. Data is never hidden silently: "off" hides a box only while it is empty, and one with data waits in "More boxes" | Yes | Yes, inside the layout editor: "Edit layout" in the patient bar turns it on ("Done" off; every page opens with it off), and only then can a box be dragged by its title bar or a "More boxes" chip, its ⚙ dialog be opened, a widget be added, the layout be reset, or another preset (Family practice, Eye care, Cardiology) be chosen, which replaces the provider's own changes after confirming; administrators can also save it as the clinic default or reset the clinic default to the built-in layout, each after confirming; saved to the provider's own layout as they go (`chartspace-editor.js`) |
| Cardiology preset: the left column and history boxes as the default without the GP-only ones (preventions, social history, medical history, ongoing concerns, reminders); the right column shows only the most recent ECG, ECHO, EST, SECHO, HOLT and ANGIO measurement (one finding per row), then "Other Cardiac Findings" (every other cardiac result, newest first). A test with no result follows the empty-box rule; a test the clinic has no measurement type for is left out. Choose it in Preferences > eChart or from the layout editor's preset list | Yes | Yes: the `CARDIOLOGY` preset (`ChartSpacePreset`), "Latest result" widgets for ECG, ECHO, EST, SECHO, HOLT and ANGIO, and a "Findings" widget for CAC, CAROT, ABI, CMRI and MIBI |
| A box reloads by itself after something is added: the popup says which box changed on a per-patient `BroadcastChannel` (as the legacy Tickler popup already does) and only that box is fetched again | Yes ("+" opens a stand-in for the popup) | Yes: ChartSpace listens on `carlos_chart_refresh_<demographicNo>` (`{block}` or `{nav: <legacy command>}`) and on the Tickler popups' `carlos_tickler_refresh_<demographicNo>`. The legacy eChart's `reloadNav` (what its popups call on their opener) now also announces the change there, so popups opened from the notes frame, from a legacy eChart tab or from ChartSpace itself reload the matching box. Its rows stay until the new ones arrive; a stale answer is dropped |
| Search the chart: filters every box and the notes as you type and marks the matches; tucked boxes with matches come back into their column, boxes with nothing matching shrink to a dimmed title bar. `/` jumps to it, Escape clears it | Yes | Yes. Boxes on the page (rows matching only in their detail card get a yellow edge). Notes on the server (`POST encounter/chartspace/noteSearch`, the words never in a URL): every note the legacy note list may show the provider (its CAISI program and role filter), locked notes never matched; the 50 newest matches are listed above the notes frame and choosing one scrolls the frame to it, loading all notes first when needed |
| Documents listed by date or grouped by type (Consult, Lab, Radiology, Others), toggled in the box header and remembered in the layout | Yes | Not yet |
| Per-box settings (the ⚙ in each box header): column, position, items to show, heading colour, bold heading, text size; and a font for the whole page. Only listed values or a `#rrggbb` colour are kept | Yes | Yes, except Order (Documents grouping not built yet); no page-wide font setting yet |
| "More boxes" tells empty boxes from boxes with data without using red (red means an abnormal result): empty ones are dashed and faded, ones with data are solid with a yellow side and a count badge, data first; its title shows a yellow ▲ and "N with data", or "all empty" | Yes | Yes |
| Empty boxes: tucked into "More boxes", collapsed to the title bar, or shown empty | Yes | Tucked into "More boxes" |
| "More boxes": one box of boxes for the whole page, at the end of the right column, that opens on hover; each tucked box remembers its own column | Yes | Yes, at the end of the right column; opens on hover (with the hover preference) or with its title bar |
| Row detail on hover: the whole row (never cut off by "…"), its date, and what the loader knows about it, such as the consultant and status of a consultation, the full prescription, or an eForm's subject. A click opens the item | Yes | Yes (`chartspace-tip.js`, written by `chartspace-rows.js`): resting on a row, or moving keyboard focus onto its link, shows a card with the whole row and its value, its markers and its date, always; then the loader's hint and details for that item, where the loader sends any (a consultation's consultant and status, for example) |
| Widgets: a box is a widget type plus settings, so one type makes many boxes. Types: Latest result (one measurement type), Findings (the latest of several types), Links (eForms, reports, calculators) and Ocean. The built-in boxes are widgets with fixed settings; a provider adds their own from "Add a widget…", and they are stored in the layout as `widgets: { id: { type, title, settings } }`. Only listed types and settings are kept, and they carry over when the layout is switched | Yes | Yes for Latest result, Findings (both from the clinic's full list of measurement types, searchable) and Links (the clinic's active eForms): "Add a widget" in the header, "Remove this widget" in its ⚙ dialog. A widget is served by id from the provider's own layout, never from request settings. Ocean too (one per layout) |
| Ocean widget: Ocean's toolbar in a box, shown only where the clinic's "Show Ocean" eChart setting is on, as in the legacy eChart (`CustomInterfaceTag`, `ocean_host`). One per layout | Stand-in rows | Yes: "Add a widget" offers it where `cme_js=ocean`; the toolbar shows following the legacy Show Ocean and Display OCEAN UI switches (`OceanWidgetType`, `chartspace-ocean.js`) |
| Photo widget: one photo of the patient in the box (opening its document), under a bar with a camera button (webcam photo, kept or retaken before saving) and a "+" button (upload an image). Each photo is filed in the chart as a "photo" document, not routed to an inbox, and replaces the one the box showed; the earlier ones stay in Documents. The box shows the newest photo the widget filed (source `ChartSpace`), never a photo filed elsewhere. A widget still titled "Photos" (its name when it showed several) is titled "Photo"; the stored type id stays `photos`. The box shares its column's height (or its line's share above the notes) like any box: it asks for the photo's height at the column's width and scales the photo, in its own proportions, to what it gets, never under 54px. The image is drawn by the document display, which checks the patient and audits each view; seeing it needs `_edoc r`, the buttons `_edoc w`. One per layout | No | Yes: `PhotoWidgetType` (the newest JPEG/PNG/WebP "photo" document the widget filed), `chartspace-photo.js`, `POST encounter/chartspace/photo` (`ChartSpacePhoto2Action`, `_edoc w` for the patient; JPEG/PNG/WebP by their first bytes, at most 10 MB; `ChartSpacePhotoPersister`). The ChartSpace page alone is served `Permissions-Policy: camera=(self)` (`ResponseDefaultsFilter`); every other response keeps the camera off |
| History (CPP) boxes and encounter notes in the centre; saved notes are read only, and the notes scroll inside the column | Yes | History boxes yes: Social and Medical History, Ongoing Concerns and Reminders above the notes, Family History, Other Meds and Risk Factors on the right (`CppNoteBlockLoader`), read-only, with the legacy checks and program filter. The encounter notes are the legacy eChart's own, in a frame in the centre column (`chartspace-notes.js`): the legacy note list and editor, which write, sign and save notes as the legacy eChart does |
| The rest of the legacy boxes: Family Doctor, Messenger and HRM Documents on the left; Disease Registry, Unresolved and Resolved Issues, Decision Support Alerts and Health Care Team on the right; each reads what its legacy box reads, with the same privilege and program checks | Yes | Yes (`FamilyDoctorBlockLoader`, `MessengerBlockLoader`, `HrmBlockLoader`, `DiseaseRegistryBlockLoader`, `IssueListBlockLoader`, `DecisionSupportBlockLoader`, `HealthCareTeamBlockLoader`) |
| New note: the legacy editor's essentials above the notes: encounter type, the "[date .: ]" stamp, Save, Sign & Save, and Sign, Save & Bill | Stand-in | The legacy note editor itself, in the notes frame (`chartspace-notes.js`), with all of these: a note is started, written, saved and signed there as in the legacy eChart. No ChartSpace editor of its own yet |
| Patient bar as header items, as OSCAR 19's eChart header: up to 3 rows of patient details (name, age, date of birth, sex, gender, pronouns, HIN, phones, email, address, city, province, postal code, MRP, next appointment, roster and patient status, chart no., language), the page's controls (layout name, Edit layout, chart search, Open legacy eChart), links to the legacy patient pages (master record, appointment history, calculators) and a space that pushes what follows to the end of its row. A detail copies itself when clicked, or is a `tel:`/`mailto:` link where the legacy header gives one | No | Yes: the layout's `header` (`ChartSpaceHeaderItem`, `chartspace-header.js`); only the details placed are sent (`ChartSpaceHeaderViewModelAssembler`, built on the legacy header's assembler). "Edit layout" is in every layout: a save without it is refused, a stored layout without it has it put back. While the layout is edited, an item is dragged by its grip (or moved with the arrow keys) within its row or to another row (an empty row shows as a place to drop), taken out with x (the patient's name asks first; "Edit layout" has no x), or added from "Add to header", which offers what is not in the header yet |
| Per-provider layout with a clinic default | Scope selector | Yes: a provider's own customised layout, else their preset choice, else the clinic's customised default, else the clinic's preset (`ChartSpaceLayoutService`, table `chartspace_layout`). Saved through `encounter/chartspace/layout` |
| The whole layout as text, to copy and keep or share, or to paste and use at once | No | Yes: "Layout as text" in the layout editor shows the layout's JSON (columns, boxes, widgets, sizes, header). "Use this layout" sends pasted text to the server, which checks it as any save (`ChartSpaceLayoutValidator.parseSubmitted`: a header without the patient's name, date of birth or Edit layout is refused); the page then shows what the server kept, reloading when the widgets changed. Text that is not JSON, or that the server refuses, changes nothing. It replaces the provider's own layout only, never the clinic default |
| Edit the layout without opening a chart | No | Yes: the template editor (`GET encounter/chartspace/template`, `ViewChartSpaceTemplate2Action`, needs `_pref w`) is the ChartSpace page for a made-up patient (`ChartSpaceSamplePatient`): "No data", "Some data" or "Lots of data", chosen in the edit bar. It takes no patient id and reads no chart: the boxes are answered in the browser with invented FAKE rows (`chartspace-samples.js` replaces the shared block requests), the notes area and the photo are placeholders, the links to the patient's pages are inert, and nothing is loaded from Ocean. It opens in editing; Done closes its window. Preferences > eChart > "ChartSpace layout editor" opens it, and its changes save as the editor's always have. On a chart, "Edit layout" opens it too (`from=echart`), starting from what that chart shows: each change is checked by the server (`method=check`, nothing stored) and shown on that chart only, marked "this chart only, not saved", kept in the chart window's own storage while it shows that patient and dropped when it opens another; "Save for every chart" stores it, "Discard changes" goes back to the saved layout. A change that adds a widget offers the chart a reload rather than reloading it, so a note being written is not interrupted. Reload does not save the note first: text typed since the note editor's last autosave (about five seconds after typing stops) is lost, so save the note before choosing Reload |

The stored-layout JSON shown at the bottom of the mockup's configuration panel was the first sketch
of a provider's own layout. The real format (`ChartSpaceLayout`, version 2) keeps the same ideas in
one place per box:

```json
{"version": 2, "preset": "familyPractice",
 "top": [], "left": ["preventions", "labs"], "right": ["w1", "allergies"],
 "boxes": {"labs": {"mode": "always", "rows": 8, "color": "#a0509c", "text": "lg", "bold": true}},
 "widgets": {"w1": {"type": "ocean", "title": "Ocean", "settings": {}}},
 "sizes": {"left": 25, "right": 22, "topRows": 18, "topColumns": 3},
 "header": [["name", "age", "dob", "layoutName", "editLayout", "spacer", "search", "legacyChart"], ["hin", "phone", "city"]]}
```

`ChartSpaceLayoutValidator` checks every value on the way in and out; only listed modes, sizes,
`#rrggbb` colours and registered widget types survive. A layout never contains patient data.

## How the page loads

- The page itself carries the layout and the header's patient details; every box loads after it.
- The first load asks for the boxes in a few requests, not one each (`encounter/chartspace/block?ids=a,b,c`,
  `chartspace.js loadAll`, `chartspace-block-fetch.js fetchBlocks`): a browser opens only a few
  connections to one server, so 30-odd requests used to queue, and each repeated the patient checks.
  Each box in a batch still has its own gate, privileges and error state. Preventions, Labs, HRM and
  Forms take longest, so each is asked for alone. A refresh of one box asks for that box alone.
- Read checks ("read by me?") for Labs and HRM are one query for all the rows
  (`OscarLogDao.findReadContentIds`); Preventions reads the patient's records and the clinic's hidden
  types once, not once per prevention type; an HL7 lab's service date is parsed from its message once
  and kept for an hour (a stored version never changes).
- The layout editor (`chartspace-editor.js`) is loaded only when "Edit layout" is clicked, or when
  the page reopens in editing. If its script cannot be loaded, the page says so and "Edit layout"
  tries again.
- Each ChartSpace window has its own chart program, chosen and checked as the legacy chart chooses
  its own (`ViewChartSpace2Action` issues a signed `chartContext`, as `Index2.jsp` does). Every box
  request and the note search send it, and the notes frame and the "Open legacy eChart" link carry
  it, so two windows open on the same patient under different programs each read under their own.
- The layout editor sends its writes one after another (each save, Save, Reset, a preset, the layout
  text, an added widget): the server applies them in the order they were made, and an answer that
  arrives after a newer change or action is not shown. Nor does it reload the page (a preset, an
  added widget or header detail), and a save that fails after an action replaced it is not sent
  again by Done.

## Test patients

Every ChartSpace change is checked against two demo patients from the development database
(`.devcontainer/db/scripts/development.sql`), which cover the two visual edge cases:

| Case | demographicNo | Patient | What it exercises |
|------|---------------|---------|-------------------|
| Full history | 1 | FAKE-Jacky FAKE-Jones | Every box has rows; Labs (81), Consultations (256) and Forms overflow, so the "6 of N" button, hover and scrolling all show. History notes in every CPP issue. |
| Minimal history | 4 | FAKE-Kevin FAKE-Vastal | Nothing on file except due preventions: every other box is empty, the right column collapses and the "Hidden" panel holds the rest. |

Open them at `/carlos/encounter/chartspace?demographicNo=1` and `?demographicNo=4` while signed
in as the devcontainer user.
