# Clinical-workflow browser checks

Seven `scripts/*-playwright-checks.js` scripts that cover clinical work the rest of
the suite leaves untouched. They are part of the standard pass described in
[deb-install-validation.md](deb-install-validation.md) and run the same way as
every other check there.

| Check | Covers | The check next to it |
|---|---|---|
| `appointment-lifecycle` | Appointment HTML label preview/print, edit, validate the Update & Receipt PDF, advance status from the day sheet, cancel, delete an appointment (+ the `appointmentArchive` row) | `schedule-quick-search-appointment` and `echart-new-patient-notes` cover **booking**; nothing covered what happens to a booking afterwards |
| `appointment-status-editing` | The status pull-down on the add and edit popups (with `ENABLE_EDIT_APPT_STATUS` absent it must still be on), a deactivated status surviving an edit-form save, and the Appointment Status Setting link on `admin.jsp` and the administration panel. `APPT_STATUS_EDITING_EXPECT=disabled` asserts the opt-out shape instead | `appointment-lifecycle` accepts either status shape, so it cannot catch the default regressing to the free-text `t` field |
| `messenger-inbox-actions` | Mark read / unread, search and clear, archive, unarchive, and the archived box | `messenger` covers composing, sending from the messenger and the chart, and that **opening** a message marks it read |
| `lab-acknowledge` | Acknowledge a result (`oscarMDS/UpdateStatus`), the lab PDF, cumulative values | `lab-macro-tickler` covers raising a tickler from a lab macro |
| `prevention-recall-report` | Run the prevention recall report over a seeded patient set and assert a patient who is due comes back as due | `prevention-brand-picker` covers recording an immunization on one chart |
| `measurement-validation` | A bad vital is **refused** and writes nothing; a good one through the same form still saves | `echart-vitals-bmi` covers the happy path on the same popup |
| `measurement-whtr` | A waist typed in inches converts to cm on double click and the waist-to-height ratio (WHtR) follows the converted waist and height at once; a waist the ratio cannot use (`86 cm`) clears the calculated ratio rather than saving `NaN` or a stale one; HT, WAIS and WHtR are stored. CARLOS ships no WHtR measurement type: a clinic adds one coded `WHtR` (Administration ▸ Customize Measurements, which stores it as `WHTR`; the page matches the code in any case) to a group that also holds HT and Waist, so the check stages one with a run-private group | `echart-vitals-bmi` covers HT, WT and BMI on the same popup; `scripts/measurement-whtr-calculation.test.js` covers the edge cases without a browser |

The appointment lifecycle check requires `pdftotext` (`poppler-utils`) to inspect
printed contents. For labels it enters through the appointment Label link, checks
screen-only controls, and verifies both nonzero and calibrated zero top offsets.
New installations default to a 24px top offset; existing `label.top` configuration
is preserved for clinics with calibrated label stock. For receipts it checks the
receipt loaded by the browser under the application CSP, its same-origin PDF link,
and the PDF patient, appointment ID, date and time. Missing PDF tooling fails the
check rather than silently skipping its content assertions.

## The rule these follow: reach it the way a user reaches it

Every surface is entered by clicking from where the user already is — the schedule's
top nav, the day sheet, the Inboxhub list, the report index, the inbox's own Compose
link. None of them is entered with a hand-built URL to the target page. That is not
a style preference; each of the following was found by following the link instead of
typing the address:

- **The messenger compose page cannot be opened directly.** `CreateMessage.jsp`
  redirects to `/index` when the session carries no `msgSessionBean`, and `/index`
  renders the **login page**. A check that navigated straight to
  `/messenger/ViewCreateMessage` would have been asserting against a login form and
  passing.
- **The Inboxhub row's link carries context a URL does not.** It appends
  `providerNo`, `searchProviderNo`, `status`, `demoName` **and `showLatest=true`** to
  the lab URL, and the acknowledge gate reads the provider context. Navigating to
  `ViewLabDisplay` directly exercises a shape no operator ever produces — and it
  hides the one thing that matters most about this route: on `showLatest=true`
  `labDisplay.jsp:319` **replaces the requested segment** with the newest lab sharing
  its accession, so the page that opens is not the segment the row named. The demo
  dataset has one accession with 31 versions, so clicking the row for segment 1
  renders segment 162. The check therefore routes the *newest* segment of a chain and
  asserts the rendered acknowledge form belongs to the segment it routed; a check
  written against the requested id acknowledges a lab that was never in the inbox.
  (Until this branch the page also resolved the patient, wrote its READ audit and read
  the "Date Received" from the requested id *before* that substitution, so an opened
  lab could show one version's results over another version's received date;
  `labDisplay.jsp` now settles the segment first and everything keyed on it follows.)
- **The day sheet needs its full day-search parameter set.**
  `providercontrol?year=&month=&day=` alone answers HTTP **200 with an empty
  document** — no error, no redirect, a blank page. Only the parameter set the
  post-login landing page uses actually renders a schedule.
- **The measurement entry form is opened by its group.** The eChart's Measurements
  module opens `SetupMeasurements` for a measurement group and saves through
  `encounter/Measurements?ajax=true`, which is how `measurement-validation` enters.
  `AddMeasurementData.jsp` — the other measurement-entry form — dereferences
  `demographic_no` and its resolved flowsheet without a guard, so it answers HTTP 500
  when either is missing; its only UI entry is the clinical flowsheet's Add links,
  which is the gap described below.
- **The prevention recall report has exactly one UI entry**, the Preventions link on
  the report index. Driving it from there is what notices the link disappearing. It
  also has a second trap: `PreventionReportController` returns the untouched form unless
  `patientSet` parses to a positive id, so picking a screening type and a date runs
  nothing and the page comes back looking the same either way. The check seeds a saved
  demographic query (`demographicQueryFavourites`) naming one patient the Flu rule must
  classify as due, selects it, and asserts that patient comes back as `No Info`.

A corollary: if a route has **no** UI entry, it does not get a check.
`prevention/printPrevention` is referenced by no JSP in the tree, so it is left
alone rather than covered through an address only a test would know.

That corollary is also why the **clinical flowsheet** (`ViewTemplateFlowSheet`, and
the `ViewAddMeasurementData` popup hanging off it) gets no check here, and it is worth
recording why rather than leaving it looking like an oversight.
`EctDisplayMeasurementsController` builds the eChart navbar's flowsheet items from
`getUniveralFlowsheets()`, then removes `diab3` unless `new_flowsheet_enabled` is
true. Of the flowsheet XML files `applicationContext.xml` injects, `diab3`
(`diabetesQueensFlowsheet.xml`) is the only `universal="true"` one, and the package
ships `new_flowsheet_enabled=false` — so on a default install the universal list is
empty and **no flowsheet item renders in the eChart at all** (measured on
2026.08.0-alpha12: the module renders its measurement values and no
`ViewTemplateFlowSheet` link). The remaining entry is dx-triggered: a patient with a
matching active `dxresearch` code gets that flowsheet's item. Covering the clinical
flowsheet therefore needs a diagnosis fixture first, and that is the recommended next
addition here — not a hand-built URL to `ViewTemplateFlowSheet`.
`flowsheet-admin` covers the administration side of the same feature and never opens
a patient's flowsheet.

## What they assert, and why that shape

**The database is the assertion; the page is the path.** Each check drives the UI
and then reads the rows that reached MariaDB. A page that shows a success banner and
writes nothing is the failure these workflows actually have, and it is invisible to
a check that only reads the page.

**Both halves of an archive.** An appointment delete writes `appointmentArchive`
then removes the `appointment` row; an archive in the messenger flips the
per-recipient status. Each is asserted on both sides, because "gone from the list" is
equally true of a working archive and of one that dropped the record.

**Bulk actions are pinned to the selected row.** A bulk action's failure mode is not
"nothing happened" but "it happened to the wrong rows", so
`messenger-inbox-actions` inspects the POST body as well as the resulting status,
and reads the per-recipient `messagelisttbl` row — the row the inbox renders. A
status written to the content row instead would look right in the database and
change nothing an operator sees.

**A defect the check found becomes an assertion once it is fixed.** An earlier
`lab-acknowledge` found that acknowledging a lab posted the lab's segment id to the
*document* queue (`updateDocStatusInQueue`) and inactivated whatever document shared
the number, and that the READ audit and the header's **Date Received** both named the
segment the Inboxhub row asked for rather than the newer version `showLatest`
rendered. All three are fixed on this branch, and the check now plants a queue link
with the lab's number and asserts it survives, reads the audit rows the open wrote and
asserts they name the rendered segment, and — read-only, from a second Inboxhub row —
opens a *superseded* lab and asserts the header carries the rendered version's
received date and not the requested one's. That last assertion needs its own fixture
because the acknowledge half deliberately routes a lab that is its own rendered
segment, so it can never see the mix-up. Measured against stock 2026.08.0-alpha12 it
fails (`rendered segment 162 ... does not carry that segment's received date`) and
against this branch it passes. While the first defect stood, the check tolerated its
console `Failed to fetch` by exact origin; that tolerance is gone and the console is
asserted clean.

**A refusal is proven against a matching acceptance.** `measurement-validation`
asserts a bad value is refused AND that a good value through the same form still
saves. Without the second half, a save that is broken for every input would pass as
"correctly rejected".

## Conventions

These use `scripts/eform-local-playwright-utils.js`, which was the suite's shared
harness despite the eForm name: `validateBaseUrl`, `gotoApp`, `login`, `wirePage`,
the recorder, `assertNoPageErrors`, `buildFailureDetails`. Those names all still
work, but the harness itself now lives in **`scripts/lib/playwright-harness.js`**
(with the JavaScript-path helpers in `scripts/lib/playwright-ui.js`), and a new
check should require those directly. The new harness adds `runCheck` (the signal
handler and the PASS/FAIL/SKIP contract), `createSqlRunner` (the `sql()` helper
below, done once), `readConfig`, and `wireStrictPage`, which fails a check on the
JavaScript signals the old `wirePage` only collected. See
[playwright-coverage-plan-2026.08.md §0](playwright-coverage-plan-2026.08.md).
Two things about the original are still worth knowing before writing another check:

- **`wirePage(page, label, recorder, dialogHandler)` takes the dialog handler.**
  There is one dialog listener per page and the fourth argument decides what it
  does. Do not add a second `page.on('dialog')`: Playwright delivers a dialog to
  every listener, so a second one that accepts races the default dismiss and
  whichever loses throws "already handled" — which shows up as a delete that never
  posts.
- **`mysql -B` escapes its output.** Backslashes, tabs and newlines come back
  escaped, so a column holding `a\_b` reads as `a\\_b`. Normalise before comparing
  text that can contain any of them.

Each check keeps its own `sql()` helper over a 0600 defaults file, as the other
data-asserting checks in the suite do, so the MySQL password never reaches a command
line. New checks should use `createSqlRunner()` from the harness instead: it is the
same 0600 option file, and it also unescapes `mysql -B` output, so the caveat above
is handled once rather than in each of the 35 private copies.

## Adding a sixth

1. **Check what the suite already covers**, per route and not per module — subtract
   the routes existing checks actually navigate to, not the ones their names suggest.
2. **Enter from where the user is.** If the only way to reach the surface is a URL,
   that is a finding about the surface, not a licence to type the URL.
3. **Assert the database.** If the check would still pass when the save wrote
   nothing, it is not covering the workflow.
4. **Clean up in a `finally`, keyed on a per-run marker**, so a failed run leaves
   the deployment as it found it.
5. **Report, don't encode, a defect.** A check that pins current broken behaviour as
   expected makes the bug permanent.
