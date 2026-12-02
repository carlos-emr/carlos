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
| Expand a box on hover (overlays the boxes below, widens toward the centre), with a provider setting to turn it off | Yes | Yes: Preferences > eChart > "Expand ChartSpace Boxes on Hover" |
| An open box stays inside the window: down when it fits, otherwise moved up just enough (never above the patient bar), and capped at the rows the window can hold with the rest scrolling inside it; the "More boxes" drawer opens upwards at the bottom of a column | Yes | Boxes yes (no drawer yet) |
| Sizes as variables (`--cs-visible-rows`, `--cs-row-h`, column widths, open-box width, hover delay) | Yes, with sliders | Variables in place; no clinic setting writes them yet |
| Each box shown, always shown, tucked away or off; moved between columns; reordered | Yes | Presets only (`ChartSpacePreset`) |
| Cardiology preset: left and centre as the default; the right column shows only the most recent ECG, ECHO, EST, SECHO and HOLT measurement (one finding per row), and a test with no result follows the empty-box rule. Switch with "Layout:" in the patient bar | Yes | Not yet (needs a measurement-type box loader and a `CARDIOLOGY` preset) |
| Cardiology workspace (draft, from a cardiology clinic's request): a wider right column (30%) for the specialist's summary: latest angiogram, revascularization status, arrhythmia status, then the latest echo, ECG, stress tests and Holter, then medications, allergies and risk factors. The left column opens with a "Cardiology Tools" box (the clinic's frequent eForms, reports and calculators, the same for every patient); GP-only boxes are tucked into "More boxes" | Yes | Not yet (needs an `ANGIO` measurement type, a source for the revascularization and arrhythmia summaries, and a clinic-configured tools list) |
| A box reloads by itself after something is added: the popup says which box changed on a per-patient `BroadcastChannel` (as the legacy Tickler popup already does) and only that box is fetched again | Yes ("+" opens a stand-in for the popup) | Not yet |
| Search the chart: filters every box and the notes as you type and marks the matches; tucked boxes with matches come back into their column, boxes with nothing matching shrink to a dimmed title bar. `/` jumps to it, Escape clears it | Yes | Not yet |
| Documents listed by date or grouped by type (Consult, Lab, Radiology, Others), toggled in the box header and remembered in the layout | Yes | Not yet |
| Per-box settings (the ⚙ in each box header): column, position, items to show, heading colour, bold heading, text size; and a font for the whole page. Only listed values or a `#rrggbb` colour are kept | Yes | Not yet |
| "More boxes" tells empty boxes from boxes with data: dashed grey italic for empty, solid red with a count for data, data first; its title says "all empty" or "N with data" | Yes | Not yet |
| Empty boxes: tucked into "More boxes", collapsed to the title bar, or shown empty | Yes | Tucked into the "Hidden" panel |
| "More boxes": a box of boxes at the end of a column that opens on hover | Yes | Not yet (the "Hidden" button) |
| History (CPP) boxes and read-only encounter notes in the centre | Yes | Placeholder text; next to build |
| Per-provider layout with a clinic default | Scope selector | Yes (`ChartSpaceLayoutService`) |

The stored-layout JSON shown at the bottom of the mockup's configuration panel is the proposed
shape for a provider's own layout: box ids, per-box mode and row count, and the size settings.
It never contains patient data.

## Test patients

Every ChartSpace change is checked against two demo patients from the development database
(`.devcontainer/db/scripts/development.sql`), which cover the two visual edge cases:

| Case | demographicNo | Patient | What it exercises |
|------|---------------|---------|-------------------|
| Full history | 1 | FAKE-Jacky FAKE-Jones | Every box has rows; Labs (81), Consultations (256) and Forms overflow, so the "6 of N" button, hover and scrolling all show. History notes in every CPP issue. |
| Minimal history | 4 | FAKE-Kevin FAKE-Vastal | Nothing on file except due preventions: every other box is empty, the right column collapses and the "Hidden" panel holds the rest. |

Open them at `/carlos/encounter/chartspace?demographicNo=1` and `?demographicNo=4` while signed
in as the devcontainer user.
