# eChart display preferences

Each provider chooses what their own eChart shows, in **Preferences > eChart** (the schedule's
"Edit your personal setting" icon). The settings and the header bar they drive follow OSCAR 19's
eChart Display Settings, so a clinic moving from OSCAR 19 sees the same chart. In OSCAR 19 these
were clinic-wide (Administration > eChart > eChart Display Settings); in CARLOS they are personal.
CARLOS adds two settings OSCAR 19 did not have: click-to-dial phone links (issue #852) and opening charts in ChartSpace (issue #4349).

| Setting | Default | What it changes |
|---|---|---|
| Display eChart Timer | Yes | The timer button in the note panel (click pastes start, end and elapsed time into the note; it turns green at 20 minutes and yellow at 50). |
| File Documents in Folders by Document Type | No | The left-column Documents panel lists one collapsed folder per document type ("consult (2)", "lab (1)", ...) instead of a list by date. Documents without a type go in "Other documents". |
| Display Date of Birth (yyyy-mm-dd) | Yes | The header bar shows the date of birth with the age as its tooltip; No shows the age with the date of birth as its tooltip. |
| Display Cell Phone Number if Available | Yes | The header bar shows the cell number (home number in the tooltip); No, or no cell on file, shows the home number, with the cell (if any) still in its tooltip as OSCAR 19 had it. A number the patient marked preferred (trailing `*`) is always shown instead. |
| Display Phone Numbers as Click-to-Dial (tel:) Links | No | Each phone number in the header bar is a `tel:` link, so a click dials it through the workstation's softphone or calling app (whatever handles `tel:` links there) instead of copying it. The link dials the digits only, keeps a leading `+`, and passes an extension typed as `x123`, `ext 123`, `ext: 123`, `extension 123` or `#123` as `;ext=123`. The tooltip is unchanged. |
| Display Health Insurance Number (HIN) | Yes | The HIN and version code in the header bar. |
| Display Patient Email Address if Available | Yes | The email address in the header bar; a mailto link when the patient consented to email for care. |
| Display Family Doctor | Yes | A Family Doctor panel at the top of the left column: the patient's "Family Doctor" professional contact (Health Care Team), else the legacy family-doctor field. |
| Display Referring Doctor | No | A Referring Doctor panel at the top of the left column: the master record's Referral Doctor, else a "Referring Doctor" professional contact. |
| Display OCEAN UI | Yes | The Ocean toolbar placeholder; No hides it on this provider's charts. Ocean must also be enabled for the clinic: `cme_js=ocean` in `carlos.properties`, and Administration > eChart > eChart Display Settings left on. On by default because the clinic switch alone decided it before this section existed, so a clinic that uses Ocean keeps it for every provider. |
| Format Encounter Notes (bold, italic, lists) | Yes, once the clinic turns it on | OSCAR 19's "Format Messages and Casenotes" (user property `markdown`). Encounter notes show their formatting marks (`**bold**`, `*italic*`, `## heading`, `-` and `1.` lists, links; `NoteMarkdown`) formatted, and the note editor offers a formatting bar. The clinic turns it on with `encounter.render_markdown=true` in `carlos.properties` (off when absent, as in OSCAR 19); only then does the row appear, and No turns it off for this provider. Off, every note shows as typed, marks included. Documents, eForms, history and email notes are never formatted, and printouts and CDS exports always carry the text as typed. |
| Open Charts in ChartSpace (Preview) | No | Opening a chart from the schedule, search or anywhere else that uses the legacy chart entry point (`encounter/IncomingEncounter`) opens ChartSpace instead (issue #4349), carrying the encounter context (appointment, reason, encounter type) along. ChartSpace's own boxes are read-only; encounter notes are written, saved and signed in the legacy note editor, which ChartSpace shows in its notes frame. ChartSpace has an "Open legacy eChart" link back to the same encounter, which adds `chartView=legacy` so it is not redirected again. A note attach, a chart opened from a message and a split chart always open the legacy eChart. Not in OSCAR 19. |
| Expand ChartSpace Boxes on Hover | Yes | In ChartSpace, a box with more rows than it shows (its header reads "6 of 18 ▾" and its last row fades) opens in place while the pointer is over it, after a short delay, overlaying the boxes below. When off, a click on the "6 of 18" count opens it. Keyboard focus opens a box either way. Stored as `chartspace_expand_on_hover`. Not in OSCAR 19. |
| ChartSpace Layout | Clinic default | Which ChartSpace layout this provider sees: a preset (Family practice, Eye care, Cardiology) or the clinic default, which an administrator sets in Administration > eChart > eChart Display Settings (Family practice when none is set). The page header names the layout in use. Saving a different choice here deletes the layout this provider customised in ChartSpace's layout editor, and they see the chosen layout as it comes; saving the same choice again keeps it. Stored per provider as `chartspace_layout` (blank: the clinic default); the clinic default is `SystemPreferences.chartspace_default_layout`. An unknown stored value is ignored and the next level applies. |

## The chart window title and the header bar

As in OSCAR 19, the chart window's title bar names the patient: `E - LAST, FIRST SEX AGE`
(for example `E - FAKE-Jacky, FAKE-Jones M 41 years`), so several open charts can be told apart in
the taskbar.

The header bar is OSCAR 19's single line in the viewer's provider colour (Preferences > Set Provider
Colour; light blue when never chosen), styled as OSCAR 19 styled it: "MRP  DOCTOR NAME" in the larger
plain font, underlined in the MRP's own colour, then the patient's details in smaller bold text: the
name (a link that opens the Master Record), sex, date of birth or age, HIN, phone, email,
and "Next Appt: <date>" (blank when nothing is booked; opens the appointment history). CARLOS keeps
its clinical calculators link and any configured chart links after them; there are no Help or About
links. Date of birth or age, HIN, phone and email are buttons that copy the value to the clipboard.

Links use OSCAR 19's blue (`#0088CC`), darkened in the same hue only as far as the provider colour
needs for 4.5:1 contrast (WCAG 2.1 AA): OSCAR's own blue reaches 2.5:1 on the default light blue and
under 4:1 even on white. On the default colour that is `#005F8E`. The bar's text is black or white,
whichever contrasts more with the provider colour (never under 4.58:1); with white text the links are
white too.

## Screenshots

Synthetic demo (`FAKE-`) patients only.

OSCAR 19 (its own `newEncounterHeader.jsp` markup and stylesheets) and CARLOS, same patient, each
under its window title:

![OSCAR 19 and CARLOS compared](images/echart-display-preferences/11-oscar19-comparison.png)

Header bar before (CARLOS's earlier two-row identity header) and after (OSCAR 19 format, default settings):

![Header before](images/echart-display-preferences/01-header-before.png)
![Header after](images/echart-display-preferences/02-header-after.png)

Preferences > eChart with the defaults:

![Preferences eChart section, defaults](images/echart-display-preferences/05-preferences-defaults.png)

The same chart with the defaults, then with every setting flipped (age instead of date of birth, no
HIN, home phone as a click-to-dial link, no email, no timer, Referring Doctor instead of Family Doctor,
documents listed by date):

![Chart with the defaults](images/echart-display-preferences/08-chart-defaults.png)
![Chart with every setting flipped](images/echart-display-preferences/09-chart-all-flipped.png)

## Implementation

- Settings: `io.github.carlos_emr.carlos.encounter.display.EchartDisplayPreference` (names, defaults),
  stored as `property` rows (`provider_no`, `name`, `"true"`/`"false"`); a provider with no row gets
  the default. Saved by `EchartDisplayPreferencePersister` from Save All
  (`ProviderPreferenceService`); read by `EchartDisplayPreferenceResolver`.
- Header bar: `casemgmt/newEncounterHeader.jsp`, built from `EchartHeaderViewModelAssembler`, styled in
  `css/encounterStyles.css` (`#header-top-row.echart-header-bar`). Window title:
  `casemgmt/newEncounterLayout.jsp` (`encounter.Index.windowTitle` + `oscar:nameage`). Click-to-dial
  URIs: `EchartHeaderViewModel.Phone#telHref()`.
- Left-column panels: `encounter/displayFamilyDoctor`, `encounter/displayReferringDoctor`
  (`EctDisplayPatientDoctorController`); Documents folders: `EctDisplayDocsController` +
  `LeftNavBarDisplay.jsp` (`displayFolders`).
- Browser check: `scripts/echart-display-preferences-playwright-checks.js`
  (`npm run test:echart-display-preferences-playwright`).
