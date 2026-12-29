<!--
SPDX-License-Identifier: AGPL-3.0-or-later
Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.

This documentation is published under the GNU Affero General Public License
version 3 or (at your option) any later version.
See https://www.gnu.org/licenses/agpl-3.0.en.html

CARLOS EMR Project
https://github.com/carlos-emr/carlos
-->

# Schedule Workspace design

This page is for developers who change the Schedule Workspace or review its security. The user
guide is [README.md](README.md). The original plan, with the reasons for each decision, is
[the implementation plan](../superpowers/plans/2026-12-21-schedule-workspace-fullcalendar.md).

## The rules the design keeps

1. **The legacy schedule gets no new features.** What is new is in the workspace only.
   `providercontrol.jsp`, `appointmentprovideradminmonth.jsp`, `schedulePage.js.jsp`,
   `appointmentFormsLinks.jspf` and `appointmentPregnancy.jspf` are not edited. The routing seam in
   `ViewProviderControlController` sends a provider who chose the workspace to `/schedule/workspace`
   (see [Routing](#routing)). The rest of what changed on the legacy path are corrections, made in
   both schedules so that they agree:
   - The day sheet (`appointmentprovideradminday.jsp`) draws a visit past midnight on both of its
     days, and its links name the day it starts (`findByProvidersAndDateRange`,
     `ScheduleWallClock.occupied`). **E** sends the date with a two-digit month and day; without
     them the chart headed the note with today.
   - The day sheet writes one row to the audit log for each view a person opens
     (`ScheduleViewAuditService`).
   - A visit without a status has a colour and can be given a status (`ApptStatusData`). The flip
     view (`scheduleflipview.jsp`) counts it as booked, and a cancelled one as free.
   - The top menu (`mainMenu.jsp`, `mainMenu.js`) runs under a strict Content Security Policy.
   - `showDocument.jsp` and `MultiPageDocDisplay.jsp` open in a session that has not seen the
     legacy day sheet.
   - The preferences pages offer the choice of schedule.
2. **Off by default.** `UserProperty.SCHEDULE_WORKSPACE_ENABLED` (`schedule_open_workspace`) wins
   when saved; otherwise the clinic default `schedule_workspace_default_enabled` applies, and it
   is off when absent (`ScheduleWorkspacePreferenceResolver`).
3. **No patient data in the page.** The page carries settings, labels and selector choices only.
   Appointments come from `/schedule/workspace/events`, checked on every request.
4. **The page enforces its own Content Security Policy** and loads nothing from another origin.
5. **Writes go through the existing services.** A move uses `ScheduleManager.updateAppointment`,
   the same locked, versioned, archived and audited edit as the Edit Appointment form. A status
   change uses `AppointmentStatusTransitionService`, as the legacy status icon does, and also sends
   the version the page drew: a visit moved to another time in the same column keeps its provider
   and its status, and the click was meant for the time shown.

## Routing

`ViewProviderControlController` sends a `GET` or `HEAD` of `/provider/providercontrol` to the
workspace only when every one of these holds; anything else renders the legacy page as before:

- the request does not carry `scheduleView=legacy` (the workspace's **Open legacy schedule** link),
  and none of the session's has since the workspace was last opened. The legacy pages' own links do
  not carry it, so the action remembers it in the session (`ScheduleViewRoute.LEGACY_CHOICE`) for a
  login the workspace would open for. The workspace page and a changed preference clear it, and the
  bare landing request goes to the workspace in any case. While it is set, `mainMenu.jsp` offers
  **Modern calendar** on the schedule pages that include it (the legacy month page; the legacy day
  sheet has a menu of its own);
- the view is the day (or week) sheet or the month, and a month request names `providerview=all`, or
  neither a `providerview` nor a `mygroup_no` (which the legacy month's site selector sends). A month
  for one provider or one group stays on the legacy month page, which is the only page that draws that
  selection;
- the session is not the mobile or archive view;
- the caller is not an `er_clerk` and may read the view's object (`_day` or `_month`) and
  `_appointment`, without which the page shows no schedule. Preferences asks the same
  (`mayOpenWorkspace`), so that it offers the workspace only where the choice is followed;
- the caller resolves the workspace on.

`ScheduleViewRoute` carries the legacy parameters across. A date is resolved as the legacy page's
lenient `GregorianCalendar` resolves it, so the previous-week link's `day=-1`, `day=0` or
`month=13` reach the same calendar date; a part that is missing or malformed takes today's value. A
missing day stays inside the month the request names: on the 31st, a link to February without a day
opens its last day, not the 3rd of March.
A bare landing request (no date, no `displaymode`) carries the clinic's
`default_schedule_viewall` (`viewall=1` unless it starts with `false`), as `providercontrol.jsp`
adds it; a `viewall` the request names is kept.

## Routes

Each route is declared on its page class in
`io.github.carlos_emr.carlos.schedule.workspace`; every request gets its own object.

| Route | Method | Privilege | Action | Answer |
| --- | --- | --- | --- | --- |
| `/schedule/workspace` | GET, HEAD | `_appointment r`, then the view's object | `ViewScheduleWorkspaceController` | `WEB-INF/jsp/schedule/workspace.jsp` |
| `/schedule/workspace/events` | GET, HEAD | as above | `ScheduleWorkspaceEventsController` | `ScheduleRangeDto` JSON |
| `/schedule/workspace/poll` | GET, HEAD | as above | `ScheduleWorkspaceEventsController` | the same JSON; not counted as activity by `LoginFilter` |
| `/schedule/workspace/status` | POST | `_appointment w`, and the column, program and site in the caller's view | `ScheduleWorkspaceStatusController` | the stored status |
| `/schedule/workspace/move` | POST | `_appointment w` | `ScheduleWorkspaceMoveController` | the new version |
| `/schedule/workspace/context` | POST | `_appointment r` (and `_pref w` to save) | `ScheduleWorkspaceContextController` | the context now |

The view's object is `_day` for the day, week and timeline views and `_month` for the month view
(`ScheduleWorkspaceMode`). An ER clerk is sent from the page to that role's own page, as from the legacy
schedule address, and refused on the other routes, whatever else the role may read or write
(`ScheduleViewRoute.erClerk`). A failed privilege check throws
`SecurityException("missing required sec object (_x)")`. A right that could not be read is neither
granted nor refused: the workspace asks with `hasPrivilegeOrThrow`, and the request fails. That
matters most for `_team_schedule_only`, `_site_access_privacy` and `_team_access_privacy`, which take
something away: "no" would show more. The write actions refuse anything but
POST with 405 and `Allow: POST`, and are registered in
`MutatorActionGetRejectionContractUnitTest`. Every JSON answer is `no-store` and `nosniff`, and
each action returns `NONE` after writing it.

### Status codes the page relies on

| Status | Meaning | The page |
| --- | --- | --- |
| 400 | malformed fields | shows the failure |
| 401, or a redirect to the sign-in pages | no session, or one past its inactivity limit | goes to `/logoutPage`, which signs out the other windows too |
| 403 | missing privilege, a column or site not offered, or a CSRF refusal | shows the failure; a CSRF refusal asks to reload. A missing privilege answers with CARLOS's permission page, told from the CSRF guard's by its marker (`carlos-permission-denied` in `securityError.jsp`) |
| 404 | the appointment is gone | reloads the range |
| 409 | stale: the version, status or provider changed | reloads the range |
| 422 | refused by a rule (`crossesMidnight`, `siteMismatch`, `templateSameDay`, `templateSameWeek`, `invalidTransition`) | names the rule |
| 428 | needs confirmation: `confirm` lists the codes (`overlap`, `otherSite`, `confirmBooking`, `confirmOnCall`) | asks about the codes not yet confirmed, then sends again with `acknowledged` set to every code confirmed so far |

## The read path

```text
ScheduleWorkspaceEventsController
  -> ScheduleWorkspaceRequestValidator   method, session, _appointment r, view object, dates, range width
  -> ScheduleRangeComposer
       ScheduleWorkspaceSettingsLoader   one preference row, one batch of user properties, clinic properties
       ScheduleResourceResolver          provider columns, groups and sites (see "Who is shown")
       ScheduleShiftLoader               scheduled days and holidays, one query each
       OscarAppointmentDao               the visible columns' appointments, one query
       ScheduleDayDataLoader             demographics, alerts, ticklers, preventions in batches
       ScheduleReferenceLoader           template codes and reason labels, from the DAOs' evicting caches
       ScheduleTemplateComposer          the template strip
       ScheduleAppointmentComposer       each appointment cell, as data
  -> ScheduleClinicMessageLoader         the clinic messages now active
  -> ScheduleRangeDto (JSON)
```

`ScheduleRangeDto` carries the mode, the dates, the clinic's date and time now (the computer's own
clock may be wrong or in another time zone), the slot grid, `canEdit`, the provider columns with
their per-day counts, the appointments, the template intervals, the month view's shifts, the
holidays, `selection`, `clinicMessages` and `warnings`. `selection` names the group and site the
range was read for, as the page's selectors name them: another tab of the session can change either,
and the page then follows it. In the week view it also lists the providers the week can switch to.
`slotMinutes` is the time axis's slot, the finest on the screen; each column's date has its own
`slotMinutes` beside its count, because under `receptionist_alt_view=yes` every provider keeps the
period of their own template (`ScheduleTemplateComposer.columnSlotMinutes`). A source that fails to
load (ticklers, prevention warnings, alerts and notes, MRP colours) is left out and named in
`warnings`; the page then shows a notice with **Retry**. `preventionsHidden` is the one token that is
no failure: the caller may not read the preventions of some patient of the range. Its notice has no
**Retry**, and once closed it stays closed until the page is opened again. Demographics are the schedule
itself, so their failure fails the request.

Times travel as the clinic's clock reads them, without a zone (`2026-12-21T09:00:00`). In the browser
every `Date` of the workspace holds that clock in its UTC fields (`render.wallTime`, `parseDate` in
`workspace-toolbar.js`), and FullCalendar runs with `timeZone: 'UTC'`. Read and write them with the
`getUTC…` methods and `Date.UTC` only. A `Date` in the browser's own zone cannot hold a time in the hour
that zone skips when its clocks change: a visit at 02:30, moved to another provider that night, would be
stored at 03:30.

A right that could not be read is not a refusal. The snapshot's `hasPrivilegeOrThrow` throws it, where
`hasPrivilege` would answer no: a failed read of `_tickler` or `_prevention` is named in `warnings` as
its source is, and one of a right that decides which patients and links are drawn fails the request.
Answered as a refusal, it would show a schedule with patients, warnings or links missing and nothing
to say so.

The legacy day sheet can draw `AR1` and `AR2` links for a pregnant patient (`appt_pregnancy`). They
come from the Ontario antenatal forms (`formONAR`, `formONAREnhancedRecord`), whose tables were removed
on 25 March 2026: `PregnancyFormsDao` has answered 0 since, so the legacy page draws none either, and
the workspace does not ask.

A patient the caller may not read is drawn as a restricted block: its column and times only, no
name, reason, tooltip or link. It still counts in the provider header, as on the legacy page. A
cancelled or no-show one is left out: its time is free, and the block says only that a time is taken.
An appointment at a site the view does not draw is neither drawn nor counted: a count of bookings the
caller cannot see would tell a caller under site access privacy that another site has patients
there (`ScheduleSiteScope.counts`).

A visit whose stored end is before its start runs past midnight, as booking reads it
(`ScheduleWallClock.occupied`). No CARLOS form stores one; they come from an import or another
system. It is drawn on both days: `findByProvidersAndDateRange` also returns the rows of the day
before the range that run into it. Its links and the provider's count belong to the day it starts,
and so do the ticklers the workspace marks it with. It cannot be dragged, because no drop can store a visit on two dates
(`crossesMidnight`); its form and its status still change it. The legacy day sheet reads the same
query and draws it the same way: it used to leave such a visit out on both days, while the count
in its header included it.

### Who is shown

`ScheduleResourceResolver` applies the legacy month page's rules
(`appointmentprovideradminmonth.jsp`) to every view, including the day and week views and the
saved group or provider the legacy day page opens on. The day page does not filter a saved choice;
the workspace does, because the same answer decides which columns the caller may read and move
appointments into (`mayView`). A provider is shown only when:

- no `mygroup_access_restriction` row of the caller names the provider or a group they belong to;
- under `_team_schedule_only`, the provider is on the caller's team, or is the caller;
- in a multisite clinic with a site selected, or under site or team access privacy with none
  selected, the provider works at that site or one of the caller's sites.

A group is offered only when the caller is not under `_team_schedule_only`, no restriction names
it, and, in the same site cases, the site lists it. A saved provider or group that the rules leave
out falls back to the caller's own column in the day views. The month view then lists no one
(`resolveMonth`), as the legacy month page shows no row for a restricted saved group.
A saved value that names no provider and no group with members opens on the caller's own schedule in
every view, as the selector then shows the default. The system provider's `-1` is such a value: the
provider search beside the selector offers `system` and saves it, but `getActiveProviders()` leaves it
out, so the legacy day sheet does not read it as a provider either.
Members a rule leaves out are left out of the group's columns. On a phone the saved choice is not
used (the legacy mobile day page shows the caller only).

A group saved to the preference is stored by `ScheduleContextPersister`, in a read-committed
transaction of its own. The provider number is the row's key, so two sessions of a provider who
has no preference row yet can both insert one when they save a first choice at the same moment;
the insert that commits second fails on the key, and that save is made again as an update of the
row the other committed. Both saves succeed, the later one standing. Read committed keeps MariaDB
11.8's snapshot isolation from reporting that insert as "Record has changed since last read"
instead. An existing row is locked before it is read (`ProviderPreferenceDao.findForUpdate`),
because the save writes every column: a preference page saving at the same moment would otherwise
have its change written back. `ScheduleContextPersisterIntegrationTest` runs both races on H2 and
on MariaDB.

A page, range or move reads the session's site, its mobile flag and the group in effect as one
snapshot (`ScheduleViewContextLoader`). The group in effect is the view chosen for this session
only, or else the saved preference. All three are read under the read side of a lock the session
holds. `ScheduleWorkspaceContextController` stores a change, and the page its site, under the write side. A read therefore
never pairs one context change's site with another's group, even when the change saved the group to
the preference. Reads do not wait for each other, and the session mutex that the rest of the
application uses is not held while the database is asked. A change is checked before it takes the
lock; when the site has changed by then, its group is checked again.

A page opened with `?site=` (a legacy schedule link) remembers that site, as the legacy page does,
unless another choice was made while the page was being built. A site the workspace stores is counted
(`ScheduleViewContextLoader.siteChoices`), and so is a group it stores, which was checked against the
session's site. Either is a later choice even when the site stays the same;
one a legacy page stores is not counted, and shows as another site. A `HEAD` changes
nothing in the session.

### Which template applies

A provider's day uses the template its schedule row names (`ScheduleShiftLoader`: the active row of
highest priority, then highest id), the provider's own template before the `Public` one of that
name, and none on a day marked unavailable. This is what the booking services read
(`ScheduleManagerImpl`); the legacy day sheet joins every matching row without an order. A template
code letter means its exact case, and the last row by id where a letter has two (the Ontario and
British Columbia data give `C` twice), as the legacy day sheet reads them; MariaDB compares the
column without case, so `ScheduleTemplateCodeDao` settles both itself. The template code screen's
lookup (`getByCode`) makes the same choice, so an edit changes the row in force; before, it took the
first row of either case, and saving `a` overwrote `A`.

### Whose preventions are read

Prevention warnings are clinical, so the range asks `_prevention r` for each patient, in the same
read-only privilege snapshot as the other rights. The question for a patient falls back to the
general right, so a right given or refused for one patient counts by itself. Ticklers are asked the
same way. The warnings are then built from the patient records the range has already read
(`PreventionManager.getWarnings(Demographic)`), with one query a patient for their preventions and
no further privilege check that could change the session.

Times are wall-clock times with no zone, as the legacy schedule shows them (`ScheduleWallClock`).
The appointment table stores the last minute (`09:14`); the calendar uses an exclusive end
(`09:15`), so a read adds a minute and a write takes it off again.

### The audit trail

`ScheduleViewAuditService` writes who was shown to whom, for the legacy day and week as well as for
the workspace's day, timeline and week: a `read` of `schedule` in the `log` table, with the view and
its dates as `contentId` and `schedule=...; providers=...; demographicIds=...` as `data`.
**Administration > Security Log Report** lists it.

- An open schedule reads itself again every few minutes, so a read is not a row. One is written when
  a person opens a view, and after that only for patients that view did not show before. The session
  remembers the patients of its last 20 views.
- The legacy page refreshes by opening its own address, so the view a schedule showed last is not
  taken for a new one. Two legacy windows on different days that refresh in turn do write a row each
  time.
- A patient who is not on record yet is recorded whichever address was read: asking for `/poll`
  instead of `/events` does not avoid the row.
- A restricted visit shows no patient, so it names none. The month views show no patient and write
  no row.
- A row that cannot be written does not keep the clinic from its schedule: the failure is logged, and
  the session forgets that view, so its next read writes a row with everyone it then shows. For that
  the row is written before the answer and in a transaction of its own, not in the background.

## The write path

`ScheduleMoveValidator` checks a move in this order:

1. every field is well formed, including the version the page drew, and the interval is whole
   minutes with its end after its start (400; a time with seconds is refused, never rounded);
2. the target column is one the caller's selector offers (403);
3. the interval ends on the day it starts (422 `crossesMidnight`);
4. the appointment still exists and is not deleted (404 `notFound`);
5. the caller may move it: write access to its patient (`_appointment w` for that patient and
   access to the patient's record), a site the view draws, and a column the caller's selector
   offers (403). This comes before anything else is said about the appointment, so a refusal
   tells the caller nothing about its version, its slot or its neighbours;
6. the appointment is still the version the page drew (409 `stale`), so a changed appointment is
   refused before the user is asked anything;
7. in a multisite clinic, a move to another provider's column keeps the appointment's site, so that
   provider must work there (422 `siteMismatch`). Otherwise the appointment would leave that
   site's schedule and still take the provider's time. The caller's own column is checked too;
8. the template rules of every slot the appointment would cover, not only the first, as when a
   booking is drawn by dragging: `Day` and `Wk` codes refuse a date outside their window (422),
   and a `Yes` code, or an on-call `Onc` code on another day, needs confirmation (428);
9. in a multisite clinic, a move to another day or provider whose schedule names another active site for
   that day (`scheduledate.reason`) needs confirmation (428): the appointment keeps its own site, and the
   patient would come where the provider is not. A day that names no site is not asked about;
10. an overlap with another active appointment of that provider, including the morning part of
   an overnight appointment from the day before, needs confirmation (428). An appointment stored
   without a start or an end counts as its whole day, as when booking. A deleted (`D`),
   cancelled or no-show appointment is not active: no schedule draws the first, and the legacy
   booking check skips the others.

A 428 answer names each warning that applies in `confirm` (`confirmBooking`, `confirmOnCall`,
`otherSite`, `overlap`). The page asks about the codes it has not confirmed yet and sends the move again with
`acknowledged` set to the comma list of every code the user confirmed. A confirmation covers the
kind of warning it names, not one appointment: a warning of another kind that appears between the
two requests is asked about, while a second overlapping appointment is covered by an `overlap`
already confirmed (the request carries codes only).

These warnings are the legacy booking prompts: they ask the person moving the appointment to
confirm, and they are not access controls. The server does not try to prove that a prompt was
shown. A challenge it issued could be fetched by the same client by sending the move once, which
is what the page does, so it would prove nothing more. The legacy pages ask less: Add Appointment
shows a double-booking banner and saves anyway, and Edit Appointment does not ask about overlaps
at all. Everything that is a control is checked on the server, under the lock: the privileges,
the patient, the site and column, the version, and the `Day` and `Wk` refusals.

The overlap warning counts every active appointment of the target provider in the interval,
across sites and programs: the rows the booking lock reads, because a provider cannot be in two
places. It can therefore tell a scheduler who may write to that column that the time is taken by
an appointment the range does not draw (another site, or another program when programs are on).
The 428 answer carries the code `overlap` only: no patient, appointment number, site or time. The
legacy Add Appointment form counts only the appointments of the session's program.

`ScheduleMovePersister` then stores the move in one transaction. It first takes the provider row
locks every booking path takes (`ScheduleDateDao.lockProviderForScheduleChange`), for the column
the validator saw the appointment in and the target column, in a fixed order, so no other booking
or move can change either schedule until the commit. Only then does it read anything, and only
with locking reads: the target day (`findDayForBooking`), then the appointment (`findForUpdate`;
404 when it is gone or deleted, 409 when its column, site or version changed). The day comes first
because the paths that lock several appointments (the day sheet's acknowledge, group cancel and
delete, recurring changes) take them in ascending id order without a provider lock: a move within
its own column and day then locks all its rows in one statement and never holds its own row while
waiting for another. The order cannot rule out a deadlock for a move between days, so when the
database ends the move's transaction for a conflict, which stores nothing, the action stores the
move once more, with every check made again. A status change is stored once more in the same way.
The persister then reads the slots' template rules again, after the locking reads so the snapshot
rule below holds, answering 422 when a rule now refuses the date and 428 when it now needs a
confirmation the user did not give, and answers 428 too when an overlap or another site of the
provider's day, which the user did not confirm, has appeared since the check. A template edited between
the two requests is therefore never applied from the earlier reading. It then calls
`ScheduleManager.updateAppointment` in the same transaction, which locks the row, checks the version
again, archives the old row and checks the caller's write access to the patient.

The rule's code definition (a letter's `Yes`, `Day`, `Wk` or `Onc`) is shared by every provider
and saved from the template code screen without the provider lock, so this second reading takes it
from the database, not from the shared template code cache (`ScheduleTemplateCodeDao.findByCodeUncached`).
A definition saved before the transaction's snapshot is the one applied, including one saved through
another server on the same database, which never evicts this server's cache. The snapshot starts at
the transaction's first plain read, which comes before the definition is read. A definition saved
after it, while the move's transaction is still open, is ordered after the move: the move takes effect as if stored
just before the save, which neither reads nor writes anything the move does. The cache is
transaction-aware and would only have stored what this transaction read when it committed, so a
cached reading here could also have put an older definition back after a newer save had evicted
it.

Reading nothing before the locks matters on MariaDB 11.6 and later. With
`innodb_snapshot_isolation` (on by default) a REPEATABLE READ transaction's snapshot starts at its
first plain read, and a later locking read of a row committed after it fails with "Record has
changed since last read". A move that read the appointment and then waited for another move's
lock would fail that way instead of asking about the overlap. `ScheduleMovePersisterIntegrationTest`
runs two moves into one free slot at once, on H2 and on MariaDB.

The confirmations for billed appointments and moves to another provider are asked in the browser,
before the request is sent, when the provider's **Confirm before moving billed or cross-provider
appointments** preference is on.

## The page

`ViewScheduleWorkspaceController` validates the request, remembers an offered `site`, builds
`ScheduleWorkspaceViewModel` with `ScheduleWorkspaceViewModelAssembler`, and sets the CSP header.
It also sets the session's `programId_oscarView` to `"0"`, as the legacy day sheet does each time
it is drawn: the legacy booking pages the workspace opens (`addappointment.jsp`, the add-record and
group-record pages, repeat booking, `AppointmentAddRecordController`) parse it, and a login that
opens only the workspace never draws the day sheet.
`workspace.jsp` is scriptlet-free. It writes the toolbar, the selectors, the clinic messages and
one JSON settings block, which the scripts read through the DOM.

The scripts in `src/main/webapp/js/schedule-workspace/` are plain browser modules on
`window.CarlosScheduleWorkspace`:

| File | Does |
| --- | --- |
| `workspace-api.js` | `fetch` for GET and POST, the CSRF header, and the failure kinds (`session`, `csrf`, `forbidden`, `notFound`, `stale`, `invalid`, `badRequest`, `confirm`, `network`, `failed`). A read is given up after 60 seconds and a write after 30, as `network`. A write first waits up to 30 seconds for the page's token; without one it is not sent (`csrf`). `unanswered` tells a write that may have been stored all the same (no answer, one that cannot be read, a server error other than 503) from one CARLOS refused |
| `workspace-renderers.js` | builds every cell, header, tooltip and the month strip's small months (`miniMonthGrid`) from DOM nodes and text only; never `innerHTML` with data. `templateNodes` draws the template strip: a cell for every slot on the screen, in the code's full colour (`#486ebd` for a code without one, as on the legacy sheet). Reversing a bill is a button, not a link: the server takes it only as a POST, and an address opened by hand would be refused. The controls inside a visit keep Enter and Space to themselves (`ownKeys`), because FullCalendar opens the visit for those keys. A link's `href`, which the browser shows on hover, has no reason while reasons are hidden and never a health number (`shownAddress`); a new tab opened by hand gets the whole address, put in for the event the browser reads it after. `showReasons` hides or shows the reasons, badge titles and addresses of a visit already drawn. `spokenNode` gives a screen reader the time and the whole name, where the cell shows a cut one |
| `workspace-toolbar.js` | dates, jumps, the multiplier, the calendar popup, the legacy link (with `curProviderName` for a zoomed provider, which the legacy day sheet heads the column with and never looks up), `scheduleUrl` (the same view in whichever schedule the preference opens), the week view's provider list, the clinic message banner, and the queue that sends group and site choices one at a time (a refused choice rolls its selector back only if no later choice was made there; a choice whose answer was lost may have been applied, so its selector keeps it and the page says the outcome is unknown and offers a reload; it is not sent again, since a newer choice in another tab may stand by then, and the selectors close until the reload, since the lost choice may still arrive and undo a later one) |
| `workspace-calendar.js` | the FullCalendar instance, loading, polling, drag and drop, status clicks and booking. While the pointer is down on the calendar (`pressed`: FullCalendar copies what a drag would undo then, and reports the drag only some pixels later), or a drag, a resize or a move the server has not answered is under way, no range replaces the events (a poll is skipped, any other load runs once they end; only the reasons are hidden or shown at once, in the visits as they are drawn: `followReasonChoices`), so a refused move puts back the one appointment it moved, and that appointment cannot be dragged again until its move is answered. What a late answer asks for (a move's question, quick search's date or alert, another group or site) waits for the pointer in the same way (`whenStill`), and runs in a timer after the release (`release`), when FullCalendar has dealt with it: a dialog would take the release for itself, and another date would change the day the drop is stored on. A dragged visit goes to the column or row under the pointer: FullCalendar alone takes the one under the middle of the visit's box, and has no option for it, so a small plugin (`pointerTarget`) narrows the place each of its components answers for the pointer. Check it when FullCalendar is upgraded (`scripts/schedule-workspace-browser.test.js` drags in all three views). A drag that FullCalendar ends without a drop gets a message (`sayNotMoved`). A selection of one snap is left to `dateClick`, which reports it too, or a click that slips would book twice. A stored move leaves the new column, time and version on the appointment at once, so the next drag does not wait for the range. Its links whose address says the old time (encounter, billing) or, when the provider changed, the old provider (master record, forms) open nothing until the range has been read (`staleMovedLinks`); a click on one says that the schedule is still loading and reads it if nothing is. After a move whose answer was lost, a read is not enough: it may have been answered before the server stored the move. `unconfirmed` keeps the version each such move was sent for, and `holdUnconfirmed` leaves those links out of every read that still has that version, until the user closes `moveUnknown`, which reads the range once more. A move refused after another view was opened is not undone there; that view is read instead. A move or a status change with no answer, a server error or an unreadable answer may have been stored after all, so the range is read again whatever the polling setting, the appointment is held (`outdated`) until that read arrives, and `moveUnknown` or `statusUnknown` stays on the page until it is closed. A failed read says so and offers Retry, whatever its kind; it is never repeated by itself, because a `404` while CARLOS starts up would then be asked again without end. A date chosen while a move is unanswered shows the loading sign until it can be read; a refusal with a reason stored nothing and is not read again. A status click is sent once until it is answered, and the appointment is then held until its new version has been read; a move and a status change of one appointment never overlap (`waitsForServer`). The date label, the legacy link and the address follow a new date at once; a slot clicked before that date's range has arrived books nothing and says the schedule is still loading. **Today** goes to the clinic date the server last gave; when that answer names a newer date (a page left open past midnight), the page moves on to it, unless another date was chosen meanwhile. FullCalendar 7 reports every date change (`datesSet`), even one inside the range shown, and each is read: the calendar counts reads by its load sequence and never assumes that a date inside the range sends nothing. A click books one slot and a drag over free time (`select`, within one day) books the minutes selected, each through the legacy template prompts (reserved, on call, same day, same week). A group or site choice with no answer may have been stored: the range is read again, the selectors take the group and site it was read for (`followSelection`) and stay closed until **Reload page** (`openServerView`), which names no provider, because the page's own address may ask for one the view now in use refuses. For the same reason a week or a zoomed view that is refused is cleared at once and gives way to every provider (`leaveRefusedView`); a refused day, which has nothing to give way to, is cleared too; refused during a drag or a move, it is cleared as soon as that is over (`refusedView`). A new site opens the page again: the groups, providers and clinic messages it offers are written by the server. `refresh1()`, once the preferences page has saved, opens `/provider/providercontrol` for the same view, so that a changed preference takes effect there and then. Both go through `leaveFor`, which waits (`leaveIfDue`) until nothing is held and no choice, move or status change is unanswered: leaving at once would cut off a move's question, or take its refusal away unread. When such a change fails meanwhile, its notice (`unread`) keeps the page until it is closed, and offers **Reload page**. A session that has ended drops the plan: the page goes to `/logoutPage` (`sessionEnded`), which signs out the other windows and ends a session that is only past its inactivity limit. The menu's counts are read with every read of the range, the background one included, at most once in 15 seconds unless a refresh was asked for. Nothing above the calendar may change during a drag, or the appointment would be let go on another row: the notices (`#sw-notices`) lie over the last rows, outside the page flow, a drag passes beneath them (`data-sw-under`), and the one line above the calendar that can change, the session-only group note, waits (`heldLayout`). A visit that is cut off, at the end of its one line (`sw-event-line`) or below the lines there is room for (`sw-event-lines`), ends in "…" (`sw-appt-cut`, from a `ResizeObserver`); its whole line shows only when that is clicked or the keyboard comes to it (`openableLine`), never on hover, where it would cover the visit the pointer is on its way to. A week draws a visit across midnight in two parts, each with a key of its own (`partKey`). A chart, master record or prescription link waits until the server has stored the visit it is for (`openForVisit`): the page behind it reads that visit from the session, and would otherwise find the last one. Until then a sign covers the link (`markOpening`). The visits' charts share a window by kind, and only the latest click for a window opens there (`latestInWindow`): the answers can come in another order than the clicks. When the answer arrives the visit is looked at again: a link that must wait for a read (`heldLink`) opens nothing, and one that was read meanwhile opens at its new address (`linkNow`). **Retry** stores the visit again if another one was stored since (`storedVisit`). The browser's own link menu cannot be made to wait: the visit is stored when the menu comes up, and a notice says when that failed. A finger needs two corrections, because FullCalendar expects the element it touched to stay in the page, and a drag draws the visit again: `holdStill` keeps the browser from scrolling the calendar under the drag, and `endTouch` ends a touch that began on a visit for the parts of FullCalendar that would otherwise wait for it and take no click of the mouse. Each read draws the visits anew, so `restoreFocus` gives the keyboard focus back to the same control (`data-sw-control`) of the same visit or heading. Without weekends, a Sunday opens the Monday-to-Friday week after it, as on the legacy page. The week's first day is the calendar's own `firstDay`, set for each view: FullCalendar 7 ignores one given inside `views`, and the month always starts on Sunday. The month view is the legacy sheet, through FullCalendar's `dayCell*Class` and `dayHeaderClass` hooks, with the last-month and next-month strip below it (`#sw-mini-months`). The strip is drawn again only for another date (`miniDate`), so a poll leaves the keyboard where it is, and the focus then goes to the same control (`data-sw-control`) of the new months, or to its month's **Last Month** or **Next Month** button. Several providers share the time column, so its times (`markTime`) are buttons that name the provider they book for (`timeProvider`): the arrow keys choose another (`chooseProvider`), whose heading is marked while the keyboard is on a time. A pointer's click there books nothing, because it does not say whose time is meant; a screen reader's press, a click without a pointer (`detail` 0), counts as Enter. On `beforeprint` the day, the timeline and the week become a table (`render.paperTable`, in `#sw-print-day`), built from the range on the screen and taken out again on `afterprint`. FullCalendar's own print layout is one picture to a printer: a page break cuts through the visits it falls on, only the first sheet has the providers' names, and a timeline prints from where it is scrolled to and ends at the paper's edge, with nothing to say that visits are missing. `#sw-print-note` says on paper what the screen says in notices and the loading sign, and that a change has not been read back yet (`outdated`), and no table prints for a range that has not been read (`rangeShown`), so an unread day is never a free one. The month prints through FullCalendar's adaptive plugin. The page's `@media print` rules leave the toolbar, the links and the tooltip off and print `#sw-print-title` (the day, the month, or the week's provider and month). On the screen each column has a least width (`COLUMN_WIDTHS`, FullCalendar's `dayMinWidth`) and the calendar scrolls sideways. When columns have different slot lengths (`ownSlots`), each is drawn with its own lines and times (`slotNodes`, in place of the shared grid's lines), FullCalendar snaps to the greatest common divisor of them all, and `toSlot` brings every click, selection, drop and resize to the slots of the column it is in, counted from the first hour shown. The hours shown are always a whole number of the axis's slots (`fitAxis`): FullCalendar gives a last slot that runs past them its full size, spreads the hours over it in the day and week, so that every visit is drawn below its time, and takes no click on the part past them. The visits wholly outside them are counted under the column's name (`outsideHours`). The hours run to the end of that slot; where it would pass midnight they stay, and the axis takes a shorter step that divides an hour (30 minutes for 45), beside columns with their own slots. A slot that midnight cuts short ends with the day. |
| `workspace-quicksearch.js` | patient search and next available slot; closing the list removes its rows, so no patient stays in the page. Its booking form opens after an answer or a page load, not after a click, so the browser may block it: `openBooking` in `workspace-calendar.js` then offers a button, as `openForm` does for a slot whose prompt took longer to answer than the browser counts a click for |
| `workspace-sync.js` | the main menu's tab counts and alerts (a count without an answer for 60 seconds is given up, and the page says that the counts are old unless a newer request has been answered), and the schedule navigation mode (the pages that report back through `window.opener`, booking and editing among them, always open as windows; the menu's sections open from here as they do from the legacy day page) |
| `workspace-shortcuts.js` | the legacy Alt-key shortcuts and the `*` reason toggle. Only the clinic's own Resources and Help addresses may leave the application: another site over HTTP or HTTPS, or a path elsewhere on this server |

Each file has a Node test under `scripts/schedule-workspace-*.test.js`; the calendar's runs it
against a stand-in FullCalendar (`scripts/lib/schedule-workspace-calendar-sandbox.js`). What depends on
real sizes and pointers runs in a browser with the real one, and needs no server
(`scripts/schedule-workspace-browser.test.js`, `scripts/lib/schedule-workspace-browser-page.js`).

### Content Security Policy

```text
script-src 'self' 'nonce-<per response>'; script-src-attr 'none';
style-src-elem 'self'; style-src-attr 'unsafe-inline';
connect-src 'self'; img-src 'self' data:; font-src 'self'
```

Browsers apply it together with the baseline policy every response carries. The page has no inline
script. The shared CSRF bootstrap (`csrf-token.jspf`) and the logout broadcast
(`LogoutBroadcastFilter`) link script files of this application, which `'self'` admits; they also
copy the page's nonce onto their tags, so the page publishes it as the `cspNonce` request attribute
before the include, as `docs/csrf-protection-architecture.md` requires. An inline block added to
either later would run only with that nonce. FullCalendar positions events with `style` attributes,
so `style-src-attr` allows them. No `<style>` element is allowed.

### FullCalendar

FullCalendar 7.2.0 and its scheduler plugin are vendored under
`src/main/webapp/library/fullcalendar/7.2.0/`, with the locales the bundles need and the classic
theme. The scheduler is used under its AGPL-3.0 licence key, offline. See the
[vendor README](../../src/main/webapp/library/fullcalendar/7.2.0/README.md) to upgrade it.

Every script and style sheet the page loads carries a SHA-384 `integrity` attribute.
`scripts/schedule-workspace-integrity.js` writes and checks them:

```bash
node scripts/schedule-workspace-integrity.js --write   # after changing a vendored or workspace file
node scripts/schedule-workspace-integrity.js           # check (also run by its Node test)
```

First-party scripts and stylesheets carry `?v=<10-hex BuildInfo.assetVersion>` (exposed to JSPs as
`${carlos:assetVersion()}`), and third-party bundles carry their version in their path. On packaged
installs, nginx compresses only vetted static JS/CSS paths (`debian/assets/nginx/carlos-emr.conf`)
and allows private browser caching only on `GET`/`HEAD` `200`/`304` responses for those versioned
static assets and static webfonts (`debian/assets/nginx/conf.d/carlos-emr-static-http.conf`). A
first-party file is kept only when the build that answers says that the `?v=` in the address is its
own (`X-Carlos-Asset-Build: current`, set by `ResponseDefaultsFilter` and removed by nginx): during an
upgrade a page of one build can ask the other build for a script, and that answer is not kept. A build
without a checksum of its scripts and styles never says so (`docs/build-identity.md`). Every page, JSON answer, redirect and error keeps
`Cache-Control: no-store`. nginx compresses
`text/html` wherever compression is on, so at those paths it answers a 403 or a 404 with a line of
plain text and never passes on CARLOS's HTML page.

## Labels

The page and script labels are `schedule.workspace.*` keys in the five
`oscarResources_{en,es,fr,pl,pt_BR}.properties` bundles, plus legacy keys the legacy page already
uses. `ScheduleMessages` removes markup and decodes HTML character references in every value it
returns, the hover text the server composes included, because several translations carry `<u>`
underlines and numeric entities. The scripts set labels with `textContent` only.

## Tests

| Layer | Tests |
| --- | --- |
| DAO batch queries | `OscarAppointmentDaoProviderRangeIntegrationTest`, `DemographicCustDaoBatchIntegrationTest`, `TicklerDaoBatchIntegrationTest` |
| Routing and preferences | `ViewProviderControlWorkspaceRoutingUnitTest`, `ScheduleViewRouteUnitTest`, `ScheduleWorkspacePreferenceResolverUnitTest`, `ProviderPropertyActionFullFormUnitTest`, `LoginFilterUnitTest` |
| Server side | `Schedule*UnitTest` and `*ActionUnitTest` in `src/test/java/io/github/carlos_emr/carlos/schedule/workspace/` |
| Audit trail | `ScheduleViewAuditServiceUnitTest` in `src/test/java/io/github/carlos_emr/carlos/schedule/service/` |
| Write contract | `MutatorActionGetRejectionContractUnitTest` |
| Scripts | `scripts/schedule-workspace-*.test.js`, `scripts/main-menu-csp.test.js` |
| Browser | `scripts/schedule-workspace-playwright-checks.js` (in `scripts/playwright-suite.json`) |

```bash
mvn test -Dtest='Schedule*UnitTest,*Workspace*Test'
node --test scripts/schedule-workspace-*.test.js
BASE_URL=http://127.0.0.1:8080/carlos node scripts/schedule-workspace-playwright-checks.js
```

The browser check turns the workspace on for the test user, adds FAKE appointments, and checks every
view, a status change, one refused because the visit has been moved since, a move onto another
appointment declined and then confirmed, a move, what
waits while the button is held down (a refresh and a late question), a click whose pointer slips, a
drag over free time that opens the booking form for the minutes selected, the reason toggle, the
address of a link while the reasons are hidden, the menu in a narrow window, a move whose answer is
lost while the page is asked to open again, the month sheet's colours, its strip and the keyboard on
it, printing (`beforeprint`, then print media) and the legacy link. It fails on
any CSP violation, console error or request to another origin, and removes what it added.
