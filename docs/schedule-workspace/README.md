<!--
SPDX-License-Identifier: AGPL-3.0-or-later
Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.

This documentation is published under the GNU Affero General Public License
version 3 or (at your option) any later version.
See https://www.gnu.org/licenses/agpl-3.0.en.html

CARLOS EMR Project
https://github.com/carlos-emr/carlos
-->

# Schedule Workspace

The Schedule Workspace is an opt-in calendar for the provider schedule. It shows the same
appointments as the legacy day sheet, and adds a provider week view, a timeline, drag-and-drop
moves and resizing. It is built on FullCalendar 7.2.0, which is shipped inside CARLOS: the page
loads nothing from any other site.

The legacy schedule stays the default unless the clinic changes it. Nothing changes for a provider
until they turn the workspace on, or, if the clinic makes the workspace its default, until they open
the schedule without having chosen either way ([Clinic default](#clinic-default)).
Every workspace page has an **Open legacy schedule** link.

| I want to… | Start here |
| --- | --- |
| Try the workspace or turn it off again | [Turn it on](#turn-it-on) |
| Make it the default for the whole clinic | [Clinic default](#clinic-default) |
| Learn what each view and button does | [Using the workspace](#using-the-workspace) |
| Know what differs from the legacy schedule | [Differences from the legacy schedule](#differences-from-the-legacy-schedule) |
| Trace a request, review permissions or change the code | [Design](design.md) |
| Follow the release work | [Issue #7452](https://github.com/carlos-emr/carlos/issues/7452), [PR #7453](https://github.com/carlos-emr/carlos/pull/7453) |

## Turn it on

1. Open **Preferences** from the schedule and go to the **Schedule** section.
2. Set **Open Schedule in Modern Calendar (Preview)** to **Yes** and save.
3. Open the schedule as usual. It now opens in the workspace.

The setting is offered only to a login that may open the workspace: one with `_day` read (the day,
week and timeline views) or `_month` read (the month view), and not the `er_clerk` role, whose schedule
is the ER clerk page. In the Ontario and BC seed data only the
`doctor` role has either; the other roles that book appointments, `receptionist` among them, have
`_appointment` only and keep the legacy schedule, whatever the clinic default says. To let such a role
use the workspace, give it `_day` read, and `_month` read for the month view. Give it `_prevention` read
too: without it the workspace shows no prevention warnings, and says so.

To go back, set the same preference to **No**, or to **Clinic default** where the clinic has not
turned the workspace on: the schedule window opens the legacy schedule as soon as the preferences
are saved. To use the legacy schedule for a while without changing the preference, choose **Open legacy schedule** in the workspace toolbar. It keeps the date, view, provider, group
and site, and you stay on the legacy schedule, whatever you click there, until you open the workspace
again: with **Modern calendar** in the top menu of the legacy month page, with the browser's Back
button, or by signing in again.

**Confirm before moving billed or cross-provider appointments** is on by default. While it is on,
the workspace asks before it moves a billed appointment or moves an appointment to another
provider.

## Clinic default

A provider who never chose gets the clinic default. It is off unless the clinic sets it. To make
the workspace the default, add this row to the `SystemPreferences` table:

```sql
INSERT INTO SystemPreferences (name, `value`, updateDate)
VALUES ('schedule_workspace_default_enabled', 'true', NOW());
```

The setting in Preferences has three choices:

| Choice | Effect |
| --- | --- |
| **Clinic default (Yes)** or **(No)** | Follows the clinic, now and after any later change. The brackets show what the clinic has set |
| **Yes** or **No** | The provider's own choice. It holds whatever the clinic sets, also while the clinic says the same |

Choosing **Clinic default** again clears the provider's own choice. The page saves this setting and
the confirmation below it only when they were changed on that page, so an older Preferences page
left open does not undo a newer choice.

![The setting in Preferences, following the clinic](../images/schedule-workspace/16-preferences-setting.png)

## Using the workspace

### Views

| View | Shows | Needs |
| --- | --- | --- |
| **Day** | The providers of the selected group side by side, as on the legacy day sheet | `_day` read |
| **Week** | One provider for five days, or seven when **Show Weekends in Week View** is on | `_day` read |
| **Month** | Each provider's working days and the clinic holidays, on the legacy month sheet (ivory days, pink holidays, grey days of the months either side, the date red on yellow), with last month and next month below it | `_month` read |
| **Timeline** | The day sheet with providers as rows | `_day` read |

Every view needs `_appointment` read. Moving, resizing and changing a status need `_appointment`
write.

### What the day sheet shows

The workspace draws each appointment from the same data as the legacy day sheet:

- the patient's name, the reason, the status icon and the status colour;
- the markers (`!`, `A`, `N`, `*`, `$`, `#` and the stop sign);
- the site and most responsible provider colours;
- the links: encounter, billing, master record, Rx, eForms, forms and quick links.

The `!` marker opens the patient's ticklers, as on the legacy page. A booking without a patient record
shows the name that was typed as **.NAME**, a dot and capitals, also as on the legacy page.

A line crosses the free time at the clinic's current time, whatever the clock of your computer says
(`display_timeline=false` turns it off). It passes behind the appointments.

The narrow strip at the start of each provider's column is the schedule template: the code's colour,
with its letter on every slot, and its description when you point at it. The appointments sit beside
the strip, so a booked slot still says what its time was kept for.

How long the slots are depends on the clinic's `receptionist_alt_view` property, as on the legacy
page:

- **`no`, the default**: every column has the slot length from your own preferences (15 minutes if you
  never set one), whichever provider it shows.
- **`yes`**: each provider's column has the slots of their own template. When these differ, 10 minutes
  for one provider and 15 for the next, each column shows its own times and lines, and a click, a
  selection or a drop lands on that provider's own slots. A provider without a template that day has
  15-minute slots.

Either way an appointment is drawn at its own start and length. When your hours are not a whole number of
slots, the last slot runs a little past them. When it would run past midnight it ends there, and the
time column counts in shorter steps, such as 30 minutes, beside columns that keep their own slots.

The hours are those of your own preferences, for every provider you look at. When a provider has visits
wholly before or after them, a line under the provider's name (in the week, under the day) says so, such as
"1 visit before 08:00". Cancelled visits and no-shows are not counted. To see such a visit, print the day,
which lists every visit, or choose wider hours in your preferences. The legacy schedule has the same line.

The tooltip lines follow the legacy order. While a provider's reasons are hidden, the tooltip
shows only the patient's name and the time, and hovering the `!`, `A`, `N` or stop-sign marker says
only what kind it is, so nothing else can be read over a shoulder. Reasons you hide are gone at once,
also while a move is still being stored. The address your browser shows
when you point at a link leaves the reason out too, and never has the health number of a quick link; the
link opens with both. The template colours, the scheduled hours, the
holidays and the appointment counts in the provider headers are also the legacy ones, except that
in a clinic with several sites a header counts only the appointments the schedule draws, and names the
site the provider is set up to work at that day, when it is one you may see.

The providers you can see follow the legacy month page's rules in every view: a provider or group
you are restricted from, a provider outside your team when you see your team's schedule only, and
a provider at another site when a site is selected or you see your own sites only, are left out.
In the day views, a saved group or provider that these rules leave out opens on your own schedule
instead. The month view then shows no working days, as the legacy month page does.
A saved choice that no longer exists, such as an emptied group, opens on your own schedule in every
view. The legacy month page shows an empty table for it.

An appointment for a patient you may not see is shown as **Occupied (Restricted)**. It has its
time only: no name, no reason and no links. Once it is cancelled or marked a no-show its time is
free, and it is not shown at all.

### Toolbar

- **Previous / Today / Next**: move by a day, a week or a month, as the view does. The
  multiplier box moves several at once, as on the legacy page. A month from the 29th, 30th or 31st
  goes to the last day of a month that is shorter.
- **Group and site selectors**: the choices of the legacy month page's selectors. A group you pick is
  saved to your preferences when you have `_pref` write, so the legacy schedule opens on it too.
  Without `_pref` write it applies to this session only, and the page says so. Picking a site opens
  the page again, because the site decides which groups, providers and clinic messages you see.
  A group or site you choose in another tab applies to this one too: its lists follow at the next
  refresh, and a week whose provider is not in the new group or site gives way to the day.
  When CARLOS does not confirm a choice, the page says so, shows the schedule and the choice the
  server is using, and keeps both selectors closed until you press **Reload page**.
- **Provider list** (week view): the week of another provider of the group.
- **View all**: show providers who are not scheduled that day.
- **Quick search**: find a patient, then book their next available slot. The arrow keys and Enter
  pick a patient; **Appt** is offered to a login that may book; Tab moves on into the results, to their Rx and Appt buttons and Add New Patient,
  and Escape closes them. The results close when you move on to anything outside the search. The
  booking form opens once the slot has been found; when your browser blocks that window, the page
  says so and **Open the appointment form** opens it.
- **Refresh** reloads the schedule. The page also refreshes on the clinic's
  `refresh.appointmentprovideradminday.jsp` interval, but not more often than every ten seconds. Either
  way the counts in the top menu (labs, messages, ticklers, consultations) and the clinic messages are
  read again. A background refresh does not keep an idle session alive: once it has run past the
  clinic's inactivity limit, the workspace goes to the sign-in page and the other CARLOS windows sign out
  with it, as from the legacy schedule.
- A [long clinic message](../images/schedule-workspace/30-workspace-long-clinic-message.png) takes a quarter
  of the window at most and scrolls there. Close it with **×**.
- The words are in the first of your browser's languages that CARLOS is translated into, as in the top
  menu, and otherwise in English.

### Mouse and keyboard

- Click a status icon to move the appointment to its next status. If someone changed it in the
  meantime, the workspace refuses the change and reloads.
- Drag an appointment to move it, or drag its bottom edge to change its length. It goes to the provider or
  the day under the pointer, wherever you hold it. While you hold the
  mouse button down, no refresh, question or other date takes the schedule from under you: they wait
  until you let go. A question about a move names the appointment, its provider, day and new time, and so does
  the message after the move, without the patient. An appointment that you let go outside the times stays
  where it was, and the page says so. A move the
  template forbids is refused with the template's reason. A move that overlaps another
  appointment, or that the template allows only after a prompt, asks first. Your answer covers
  that kind of warning: if a warning of another kind appears while you answer (an overlap after
  a template prompt, say), the workspace asks about it too, but another appointment that lands in
  the same place is covered by an overlap you already accepted. An appointment cannot cross
  midnight. The template's rules apply to every slot the appointment would cover, not only the
  first. You can move only an appointment whose patient you may change, at a site the schedule
  shows, in a column you may see; in a clinic with several sites, the provider you move it to must
  work at the appointment's site. If that provider is set up for another site on the new day, the page asks
  first, because the appointment stays booked at its own site.
- A visit that runs past midnight (an import can hold one) is drawn on both days, here and on the
  legacy schedule. It cannot be dragged; open it to change its time.
- Click an empty slot to book an appointment there. To book a second appointment at a time that has
  one, click the template strip beside it.
- When one provider's day is shown, each time in the time column books too, with the mouse or the
  keyboard: Tab to the time and press Enter. In the week view the times do not book, because they
  stand beside several days: click the day's own column.
- With several providers, Tab to a time, choose the provider with the left and right arrow keys (up and
  down in the timeline) and press Enter. The heading of the provider chosen is outlined. With the
  mouse, click the provider's own column.
- Where the window is too narrow for the columns, the calendar scrolls sideways. An appointment with
  more on it than it has room for (two at the same time, say, or many form links) ends in **…**, whether
  it is one line high or more: click it to see all of it, over what is beside and below it, until the
  pointer leaves it. With the keyboard, it opens when you come to the appointment. Pointing at an appointment never covers the one
  beside it.
- An appointment takes one change at a time. Once a move has been saved you can move it again or change
  its status at once. After a status change it takes the next one once the schedule has been read again.
- After a move, its **E** and **B** links open only once the schedule has been read again: they would
  begin a note or a bill at the old time. So do **M** and its forms, if it went to another provider.
  This takes a moment, unless the schedule cannot be read; the page then says so and offers **Retry**.
- If CARLOS does not answer when you move an appointment or change its status, the page reads the
  schedule again and says that the change may not have been saved. The message stays until you
  close it, and the appointment cannot be dragged or changed until the schedule has been read. After a
  move without an answer, those links stay away until the schedule shows the appointment's new version
  or you close the message: CARLOS may still be about to store the move. Check the appointment first.
- **E**, **M** and **Rx** open once CARLOS has noted which appointment they are for, so the prescription
  page can select the clinic site. An hourglass covers the link until then. All
  appointments share one window for each of the three, so of two you click in a row only the later one opens
  there; for a login that opens tabs, each opens in its own. When CARLOS does not confirm it, nothing
  opens and the page says so; click again. When your browser blocks the window because the answer took a while, the page
  says so and **Retry** opens it. If the appointment was moved while you waited, the link opens for its new time, or the
  page says that the schedule is still loading. **Open link in new tab** in the browser's own menu cannot wait: CARLOS
  notes the appointment when the menu comes up, and the page says so if that failed. Close such a tab and open it again.
- Health Tracker uses the appointment of the chart you opened it from. If you open another visit
  for the same patient, each tracker keeps its own measurements and note linked to its own visit.
  A chart opened without an appointment saves without a visit link.
- When the page has to be opened again (another site, or preferences you have just saved), it waits for
  a move or a status change that has not been answered. If that change is refused, the page stays until
  you have closed the message, or pressed **Reload page** on it.
- Messages appear over the last rows at the bottom right, so that one that comes or goes never moves
  the schedule under the pointer. Close one with **×** to see what is behind it.
- On a touch screen, tap an appointment or a free time as you would click it. To move an appointment, hold it
  for a second, until it lifts, and then drag it. Let go without dragging and it gets a handle to change its
  length. To book several slots, hold a free time for a second and drag.
- Drag over free time in one column to book the time you selected: the booking form opens with
  that start, end and length. As with a click, a reserved or on-call slot in the selection asks
  first, and a same-day or same-week slot you may not book yet is refused. A selection stays
  within one day. If your browser blocks the form's window, because answering took a while, the page
  says so and **Open the appointment form** opens it.
- Click a week number in the month view to open that week, and a day number to open that day.
  Below the month, **Last Month** and **Next Month** step the month, and the weeks and days of
  the two small months open their week and day, as on the legacy month page. With the keyboard, the
  focus stays on the button you pressed while the months change.
- Pointing at an appointment shows its details, and so does coming to it with the keyboard. A screen
  reader reads its time and the patient's whole name. It finds the times that book as buttons, each with the
  minutes it books, and the week's day headings as buttons that open the day.
- Print the page (Ctrl+P) for the schedule on paper, headed with the day, the month, or the week's
  provider and month. The toolbar and the links stay off it, and each appointment keeps its status
  icon.
  - The day, the timeline and the week print as a table with every slot and every appointment, whatever
    part is on the screen. No page break cuts a row, and each sheet repeats the names or the days. An
    appointment longer than a slot goes on as **↓** and its name in the rows below. One that does not
    start on a slot's line says when it is.
  - The month prints with the two small months, without their **Last Month** and **Next Month** buttons.
  - A schedule that is still loading, did not load, or lacks some details says so under the heading. So
    does one printed before CARLOS has answered a move or a status change: that appointment may be at its
    old time on the paper. One printed after the answer, and before the schedule has been read again,
    says so too: that appointment may still have the colour of its old status.
- The legacy keyboard shortcuts work. Each is Alt with the letter your language's bundle assigns
  (in English: Alt+C calendar, Alt+N month, Alt+T today, Alt+V view all, Alt+S search, Alt+I
  ticklers, Alt+L inbox, Alt+M messages, Alt+O consultations, Alt+R reports, Alt+P preferences,
  Alt+A administration, Alt+D documents, Alt+E resources, Alt+H help, Alt+W workflow; Alt+B billing
  in the month view; Ctrl+Q logs out). Shortcuts do nothing while you type in a field.
- On an appointment, Tab reaches the status icon, the `!` marker and each link; Enter opens the one
  that has the focus. When the schedule is read again, after a status change or in the background,
  the focus stays where it was.
- `*` shows or hides the reasons, when the clinic has
  `TOGGLE_REASON_BY_PROVIDER` on. The choice is remembered per provider in the browser, as on the
  legacy page. A change made while you drag an appointment, or while a move is being saved, shows at
  once too.

### Open legacy schedule

The link opens `/provider/providercontrol?scheduleView=legacy` with the current date, view,
provider, group and site. `scheduleView=legacy` tells the schedule's routing not to send you back
to the workspace, and the routing remembers it for the session, because the legacy pages' own links
do not carry it. Opening the workspace, changing the preference or asking for
`/provider/providercontrol` without a date ends that.

The legacy month page for a single provider or a single group stays the legacy page: the
workspace month shows all providers or your group, so those links keep opening the page that
shows what they ask for.

## Screenshots

FAKE demo data, the `carlosdoc` login, 21 December 2026, 1440 by 1000 pixels at twice the pixel
density. Each appointment is painted in its status colour, as on the legacy day sheet.

| Workspace | Legacy |
| --- | --- |
| ![Day view](../images/schedule-workspace/01-workspace-day.png) | ![Legacy day sheet](../images/schedule-workspace/06-legacy-day.png) |
| ![Month view](../images/schedule-workspace/03-workspace-month.png) | ![Legacy month](../images/schedule-workspace/07-legacy-month.png) |

- [Week view](../images/schedule-workspace/02-workspace-week.png): one provider, Sunday to
  Saturday; days with no schedule say **[not on Schedule]**.
- [Timeline](../images/schedule-workspace/04-workspace-timeline.png): providers as rows.
- [Day view with the reasons turned off](../images/schedule-workspace/05-workspace-day-reasons-off.png)
  by the provider header's **\*** button.
- [Tickler opened from the top menu in focused mode](../images/schedule-workspace/08-workspace-menu-focused.png):
  the section opens in place inside the schedule shell, as from the legacy day page.
- [Drag-select booking](../images/schedule-workspace/09-workspace-drag-select.png): the shaded band
  from 15:00 to 15:45 is the selection; releasing it opens the booking form for that hour.
- [Month view printed](../images/schedule-workspace/10-workspace-month-print.png) and
  [day view printed](../images/schedule-workspace/11-workspace-day-print.png): the toolbar and menu
  are left out, the month keeps the two small months below it, and the whole day prints as a table,
  not the part scrolled into view. The timeline prints as the same table.
- [Five providers with the template strip](../images/schedule-workspace/14-workspace-template-strip.png):
  each slot's code beside the appointments. The calendar scrolls sideways to the fifth provider.
- [Providers with 10 and 15 minute slots](../images/schedule-workspace/15-workspace-own-slots.png), with
  `receptionist_alt_view=yes`: every column has its own times.
- [45-minute slots to midnight, before and after](../images/schedule-workspace/26-workspace-slots-to-midnight.png):
  every visit is drawn at its time, and the last slot, 23:45, ends with the day.
- [A computer whose own clocks skip 02:00 that night, before and after](../images/schedule-workspace/27-workspace-clock-change.png):
  a visit let go at 02:30 is stored at 02:30. Times are the clinic's, whatever zone the computer is in.
- A visit from 17:00 to 09:29 the next morning, before and after, in
  [the workspace](../images/schedule-workspace/29-workspace-overnight-visit.png) and on
  [the legacy schedule](../images/schedule-workspace/28-legacy-overnight-visit.png): both draw it on both
  days. The legacy schedule had counted it in the heading and drawn it on neither.
- [Two visits at the same time in narrow columns](../images/schedule-workspace/20-workspace-side-by-side.png):
  each line ends in **…**, and the second one has been opened. The message at the bottom right lies
  over the schedule.
- [A moved visit while the schedule cannot be read](../images/schedule-workspace/22-workspace-moved-links-wait.png):
  the details already give the new time, and **E** and **B** are grey until **Retry** has read the
  schedule.
- [A move CARLOS did not answer](../images/schedule-workspace/24-workspace-move-unknown.png): the 09:45
  appointment is drawn where the schedule has it, without **E** and **B** until the message is closed.
- [A status click on a visit moved since](../images/schedule-workspace/25-workspace-changed-elsewhere.png):
  the first visit was drawn at 09:00 when its status icon was clicked, and had been moved to 10:30.
  Its status is unchanged, and the schedule shows the new time.
- [A booking form the browser blocked](../images/schedule-workspace/23-workspace-booking-blocked.png):
  the message at the bottom right has a button that opens it.
- [A slot clicked while the next day is loading](../images/schedule-workspace/12-workspace-range-loading.png):
  the date has moved on, the day's appointments and template are still being read, and the click
  books nothing and says so.
- A visit with no status, white and readable on the
  [legacy day sheet](../images/schedule-workspace/17-legacy-visit-without-status.png) and white with an edge
  on [the workspace](../images/schedule-workspace/18-workspace-visit-without-status.png).
- A visit with no status in [Flip View](../images/schedule-workspace/19-flip-view-visit-without-status.png),
  which opens from both schedules: 10:00 is booked by a visit with no status and 13:00 by an ordinary one,
  while 11:00 (cancelled and signed) and 12:00 (deleted) are free.
- [A move refused in a clinic with two sites](../images/schedule-workspace/13-workspace-site-mismatch.png):
  the appointment stays with its provider, because the other one does not work at its site. Each
  appointment carries its site's colour beside the status and its site's name at the end of the line.

## Differences from the legacy schedule

- **Moves are checked on the server.** A move or resize carries the version of the appointment
  the page drew. If someone else edited it in the meantime, the move is refused and the page
  reloads; it never overwrites a newer edit.
- **A slot is booked only from a loaded day.** The legacy page draws a day only once it has read
  it. The workspace moves to a new date at once and reads it in the background; a slot clicked
  before that read arrives opens nothing, so a booking never skips that day's template rules, and
  the page says the schedule is still loading.
- **A day off has no template.** A provider marked unavailable for a date has no template colours
  and no booking rules on it, as in online booking. The legacy day sheet still paints the template
  saved with the day off.
- **A provider's own template wins.** When a provider and the public templates use one name, the
  provider's own is used, as in online booking. The legacy day sheet can draw either.
- **Prevention warnings need `_prevention` read.** The legacy day sheet shows the stop sign to
  anyone who sees the schedule. Here it takes the right to read that patient's preventions: a right
  given or refused for the patient decides, and where there is none, the role's general
  `_prevention` read does. Give the role that general right to show the warnings of its patients.
  When warnings are left out for lack of the right, a notice says so until you close it.
- **Patient data is loaded in batches.** The legacy page reads each patient once per appointment.
  The workspace reads each range's patients, alerts and ticklers in a few queries.
- **A missing part says so.** If ticklers, prevention warnings, alerts or notes cannot be loaded,
  the schedule still opens and a notice names what is missing, with **Retry**. It does not look like
  "no ticklers".
- **Several providers share one time column.** The legacy page gives each of them a time column of their
  own, whose times are links. Here a click on a provider's column or template strip books, and with the
  keyboard the arrow keys choose the provider whose time Enter books. Where the providers' slots have
  different lengths, a slot that starts between two times of the shared column is reached by showing its
  provider alone: choose their name.
- **Background refreshes and your own clicks are told apart.** The legacy page's refresh and a click
  on another day both load `/provider/providercontrol`. The inactivity timer ignores the refresh and,
  where the browser does not say that a person started the request, the click as well. The
  workspace's background refresh (`/schedule/workspace/poll`) is ignored the same way, so an idle
  session still times out, while the page and the ranges you ask for (`/schedule/workspace` and
  `/schedule/workspace/events`) count as activity. The refresh only starts the timer of a session that
  has none.
- **The audit log says who looked.** Opening a day, timeline or week on either schedule leaves one entry in
  **Administration > Security Log Report**: whose schedule, which dates, and the numbers of the patients
  shown, never their names. A page that refreshes itself adds an entry only for patients it had not shown.
- **A visit with no status is white, with an edge.** So is one whose status the clinic has since removed.
  It has no status icon to click: open the visit and choose a status there.
  Signing its chart note leaves it without one.
- **Patient names are cut at one length.** A cell shows as many characters of a name as your
  **Maximum Patient Name Length** preference, or else the clinic's length (11, or 25 with
  `APPT_SHOW_FULL_NAME=true`), as the legacy page does for your own schedule. The legacy page's
  longer names when only one or two providers of a group are scheduled, and its two-letter names
  for five or more, are not copied: a cell clips a name that does not fit, and hovering shows the
  whole name.
- **Strict Content Security Policy.** All of the page's code is in script files, the shared CSRF
  bootstrap and the logout broadcast included; the page has no inline script. It loads nothing from
  another site. See
  [Design](design.md#content-security-policy).

- **One provider's day.** An address that asks for one provider's day shows that provider. The legacy
  day sheet, for a login whose saved view is another single provider, goes on showing the saved one.

The appointment popups themselves (add, edit, search, group records, repeat booking) are the
legacy ones, unchanged.
