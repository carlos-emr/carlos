<!--
SPDX-License-Identifier: AGPL-3.0-or-later
Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.

This documentation is published under the GNU Affero General Public License
version 3 or (at your option) any later version.
See https://www.gnu.org/licenses/agpl-3.0.en.html

CARLOS EMR Project
https://github.com/carlos-emr/carlos
-->

# Opt-In MVC Schedule Workspace (FullCalendar v7 Premium) — Implementation Plan

- **Tracking issue:** [#7452](https://github.com/carlos-emr/carlos/issues/7452)
- **Target branch:** `release/2026.08` (branched from `dd5a1197`)
- **Delivery model:** **One consolidated PR** — this commit establishes the reviewed design and implementation plan only; implementation commits will be added to this same PR after plan sign-off.
- **Architectural baseline:** [CARLOS web MVC standard](../../architecture/mvc.md), [Layer Names](../../architecture/layer-names.md), [Library Conventions](../../architecture/library-conventions.md), [Content Security Policy](../../security/content-security-policy.md), and [ChartSpace Design](../../chartspace/design.md).

---

## 1. Goals & Non-Negotiable Invariants

1. **Zero change to the default legacy schedule and workflows**
   - Default preference is **OFF** (`schedule_open_workspace` = inherit → clinic default `false`).
   - Legacy schedule JSPs and dynamic scripts (`providercontrol.jsp`, `appointmentprovideradminday.jsp`, `appointmentprovideradminmonth.jsp`, `schedulePage.js.jsp`, `appointmentFormsLinks.jspf`, `appointmentPregnancy.jspf`) are **not modified**.
   - Every existing appointment popup (`addappointment`, `editappointment`, `appointmentsearch`, `appointmentgrouprecords`, `appointmentrepeatbooking`, `appointmenteditrepeatbooking`), clinical launch (`IncomingEncounter` / ChartSpace, `DemographicEdit`, `billing`, `rx/choosePatient`, `ViewTicklerMain`, `ProgramReferral`), and helper popup (`ViewReportdaysheet`, `FlipView`, `ViewReceptionistFindProvider`, `CalendarPopup`, `ViewProviderPreference`, `Scratch`) continues to work unchanged.
   - Users who opt in always have a one-click **Open legacy schedule** link (`?scheduleView=legacy`) carrying the current date, view, provider, group, and site.
2. **Proper CARLOS MVC separation**
   - **Struts 2** for HTTP dispatch (Spring prototype beans, `strict-method-invocation="true"`, explicit `<allowed-methods>`), **Spring** services/assemblers/persisters for business rules and transactions, **scriptlet-free JSP** (`WEB-INF/jsp/schedule/workspace.jsp`) for rendering, and **static SRI-pinned JS/CSS** for client interactions.
   - Eliminate the legacy JSP's N+1 DB queries (`Demographic`, `DemographicCust`, `Tickler`, `PreventionManager`, `UserProperty`, `ProviderDao`) with batched data loading and bounded Caffeine reference caches (zero PHI cached).
3. **Preserve CARLOS's familiar color scheme, density, reason toggle, and mouseover UX**
   - Keep the exact CARLOS visual tokens (`#486ebd`, `#3EA4E1`, `#00A488`, `#F4EaD7`, `#0097cf`, `#bfefff`, `silver`, `whitesmoke`, `ivory`/`pink`, `2px dotted tomato`, `ApptStatusData.bgColor`), compact single-line appointment density, per-provider `*` reason toggle (click + keyboard key) with shared `localStorage` state, and complete privacy-aware hover/mouseover behavior.
4. **FullCalendar v7.2.0 Premium — offline, zero telemetry, strict CSP**
   - Vendored locally under `src/main/webapp/library/fullcalendar/7.2.0/` with SHA-384 SRI digests; zero CDN loads; offline AGPLv3 license key; enforcing CSP including `connect-src 'self'`; Playwright assertion verifying zero requests leave the CARLOS origin.
5. **No silent failures**
   - Every concurrency conflict (`409`), privilege refusal (`403`), session timeout (`401` / login redirect), CSRF error, validation error (`400`/`422`), and partial auxiliary load failure (preventions, ticklers, clinic messages, tab alerts) produces explicit UI feedback and preserves clinical safety.

### Out of Scope for This PR (Follow-On Track)
- Rebuilding `addappointment.jsp` / `editappointment.jsp` into inline modals/drawers (all booking/edit/repeat/group dialogs remain the existing tested Struts routes in this PR).
- Modifying schedule template administration screens (`scheduletemplatesetting.jsp`, `scheduletemplateapplying.jsp`, etc.), other than optional cache invalidation hooks on template-code / appointment-status edits.

---

## 2. Licensing Policy (Per-File Matrix)

CARLOS `release/2026.08` will be AGPL-3.0-or-later at merge time. Every file touched or created in this PR follows this exact policy:

| Category | License Header | Notes |
| --- | --- | --- |
| All brand-new standalone CARLOS production Java files (`io.github.carlos_emr.carlos.schedule.workspace.*`), new JSP (`workspace.jsp`), CSS (`schedule-workspace.css`), JS (`js/schedule-workspace/*.js`), SRI integrity script, docs, pure JUnit 5 unit tests, Node/Playwright tests | `SPDX-License-Identifier: AGPL-3.0-or-later` | Clean-authored CARLOS files extending only Apache-2.0 `ActionSupport` or standalone JDK/Spring types (matching `integration/oneid/*` and `integration/cms/*`). |
| New test classes extending GPL-3.0-or-later `CarlosTestBase` or `CarlosUnitTestBase` | `SPDX-License-Identifier: GPL-3.0-or-later` (or `AGPL-3.0-or-later` if those base classes have transitioned before merge) | Matches `#7424` provenance rule for subclasses of GPL-3.0-or-later test bases. |
| Existing modified CARLOS files (`ViewProviderControl2Action`, `LoginFilter`, `UserProperty`, `ProviderPropertyAction`, `providerpreference.jsp`, `mainMenu.jsp`, `struts-scheduling.xml`, `OscarAppointmentDao*`, `DemographicCustDao*`, `TicklerDao*`, `oscarResources_*.properties`, `release-2026.08-node-cases.json`) | **Preserve existing license header verbatim** (add CARLOS 2026 modification notice where appropriate) | Never re-header inherited files in a feature PR. |
| Vendored FullCalendar v7.2.0 (`src/main/webapp/library/fullcalendar/7.2.0/`) | Preserve upstream `LICENSE.txt` verbatim (`MIT` for `fullcalendar`, `AGPL-3.0` for `fullcalendar-scheduler`) + record in `debian/copyright` | `schedulerLicenseKey` defaults to `'AGPL-My-Frontend-And-Backend-Are-Open-Source'` with optional `carlos.properties` override (`schedule.workspace.fullcalendar_license_key`). |

---

## 3. Privacy, Telemetry & CSP Verification (FullCalendar v7.2.0)

Direct audit of upstream `fullcalendar/fullcalendar-workspace` (v7.2.0):
- **License key check (`premium/packages/preact-scheduler/src/common/license.tsx`)** is 100% offline/client-side (exact match on `'AGPL-My-Frontend-And-Backend-Are-Open-Source'` or regex/date check on commercial keys). Zero network requests.
- **Zero telemetry / storage / cookies**: Zero occurrences of `navigator.sendBeacon`, `XMLHttpRequest`, `WebSocket`, `EventSource`, `document.cookie`, `localStorage`, `sessionStorage`, or `indexedDB` in FullCalendar core or scheduler.
- **Zero external font/asset fetches**: FullCalendar v7 draws built-in icons as inline SVGs and distributes plain static CSS (no runtime `<style>` tag injection, resolving v6 issue `#7353`).
- **Supplemental external-feed plugins (`google-calendar`, `icalendar`) are NOT vendored or loaded.**

### CARLOS Defense-in-Depth Controls
1. **Local vendoring + SHA-384 SRI**: All FullCalendar JS/CSS/locale files live under `src/main/webapp/library/fullcalendar/7.2.0/` and carry `integrity="sha384-..."` verified in CI.
2. **Enforcing per-view CSP** (intersected with `ResponseDefaultsFilter`'s baseline `frame-ancestors 'self'; base-uri 'self'; object-src 'none'; form-action 'self'`):
   ```http
   Content-Security-Policy: script-src 'self'; script-src-attr 'none'; style-src-elem 'self'; style-src-attr 'unsafe-inline'; connect-src 'self'; img-src 'self' data:; font-src 'self'
   ```
   - `style-src-elem 'self'` blocks `<style>` tag injection while `style-src-attr 'unsafe-inline'` allows FullCalendar's element-level positioning attributes (`style="top:...; bottom:...; --fc-event-color:..."`).
   - `connect-src 'self'` has the browser refuse any `fetch`, `XMLHttpRequest`, `WebSocket`, `EventSource` or `sendBeacon` to another origin. It does not govern navigation: the page still opens the clinic's own Resources and Help addresses.
   - `request.setAttribute("carlosLinkedScripts", Boolean.TRUE)` ensures shared filters keep linked-script mode with zero inline scripts.
3. **No PHI caching or storage**:
   - `Cache-Control: no-store` and `X-Content-Type-Options: nosniff` on `/schedule/workspace` and every `/schedule/workspace/*` JSON endpoint.
   - `localStorage` holds only non-PHI UI toggles (`reason_<providerNo>`, `hideCancelled`, `dateMultiplier`); `sessionStorage` holds only non-PHI coordinates (`carlosPendingAppt` with `demographicNo` only, matching legacy) and Clinic Message dismiss hashes.
4. **Playwright network egress assertion**: Automated E2E test fails if **any** request is sent to a non-CARLOS origin during initial load, navigation, drag/drop, status cycling, or polling.

---

## 4. Visual Fidelity, Color Scheme, Reason Toggle & Mouseover Spec

### 4.1 Exact Color Scheme & Layout Parity

Sourced directly from `src/main/webapp/css/receptionistapptstyle.css`, `src/main/webapp/css/topnav.css`, `appointmentprovideradminday.jsp`, and `appointmentprovideradminmonth.jsp`:

| UI Region | Exact Legacy Visual Spec | Workspace Implementation (FullCalendar v7.2.0) |
| --- | --- | --- |
| Grid frame & cell borders | `#486ebd` navy (`2px solid #486ebd`), outer `#C0C0C0` | Custom `schedule-workspace.css` + v7 hooks (`tableBodyClass`, `slotLaneClass`, `dayLaneClass`, `resourceColumnDividerClass` — never `border: none` on dividers to avoid 1 px drift) |
| Top nav bar (`#firstTable`) | `#FFFFFF` bg, `1px solid #c0c0c0` bottom, `25px` height, `#00283c` bold links, `#486ebd`/`#fff` hover, `#d9d9d9` active tab, `red` / `#bf6cf7` alert counts | Identical semantic markup & CSS above FullCalendar (`headerToolbar: false`), bound via `addEventListener` (zero inline `onclick`) |
| Date / Filter bar (`#ivoryBar`) | `whitesmoke` (`#f5f5f5`), `25px` height; inputs/selects `#F4EaD7` bg + `1px solid #0097cf` border; Quick Search `#fff` + `#adb5bd` border | Custom toolbar above FullCalendar driving `calendar.prev/next/today/gotoDate/changeView`, plus `Open legacy schedule` link |
| Provider column headers (`.infirmaryView`) | Alternating `#bfefff` and `silver` (`#c0c0c0`), sticky (`height: 25px`), `[W] [DS*] [S] (o) Provider Name (count) [*]` | `resourceDayHeaderClass` (alternating even/odd index) + `resourceDayHeaderContent` DOM nodes + `tableHeaderSticky: true` (padding on inner wrapper per v7 `skeleton.css` rule) |
| Time axis (`.scheduleTime00` / `.scheduleTimeNot00`) | `:00` = `#3EA4E1`, non-`:00` = `#00A488`, `#ffffff` text, `12px`, `2px solid #486ebd` | `slotHeaderClass(info)` checking minute `=== 0` → `.sw-slot-00` / `.sw-slot-sub`, padding on `slotHeaderInnerClass`; clicking a slot header opens `addappointment` |
| Schedule template strip (`.hourmin`) | Per-`ScheduleTemplateCode.color` (default `#486ebd`), black text on custom color else white | Resource-bound `display: 'background'` events via `backgroundEventClass` + `backgroundEventContent` rendering a narrow (`~16px`) left-edge colored code strip + subtle tint |
| Appointment cards (`td.appt`) | `ApptStatusData.bgColor` fill, `2px solid #486ebd` border, `#00283c` bold links, `red` hover, single-line dense flow (`line-height: 1.15`, `font-size: 12px`) | `eventClass` (`.sw-appt`, `.sw-cancelled`, `.sw-restricted`) + `eventContent` pure DOM nodes (`textContent` only) using `--fc-event-color` for background and `#486ebd` border override; `slotEventOverlap: true` for double-booking |
| Current-time indicator | `2px dotted tomato` (respecting `display_timeline`) | `nowIndicator: true` + `nowIndicatorLineClass` styled `border-top: 2px dotted tomato` |
| Clinic messages banner | `#fff3cd` bg, `1px solid #ffecb5`, `#664d03` text | Dismissible banner using identical `sessionStorage` key (`clinicMsgDismissed:<provider>:<loginEpoch>:<id>:<expiry>:<hash>`) |
| Month view (`dayGridMonth`) | `ivory` (`#fffff0`) day cells, `pink` (`#ffc0cb`) holidays, `.date` (`red` on `yellow`), `.datephour` (`brown`), `.datepreason` (`green`), site color pills | `dayCellClass` (holiday vs regular), `dayCellTopContent` date + holiday name, shift events from `ScheduleDate` (NOT individual patient appointments), plus prev/next mini-month strip with clickable week numbers via `ScheduleWeekLink` |

### 4.2 Reason Toggle (`*` Button + Keyboard Key) & Full Mouseover Behavior

- **Per-provider `*` toggle**: Every provider column header includes the `*` expand/collapse reason button (gated by `TOGGLE_REASON_BY_PROVIDER`, default `true`, localized `provider.appointmentProviderAdminDay.expandreason`), backed by the **exact same `localStorage` keys (`reason_<providerNo>`)** and `SHOW_APPT_REASON` default (`no` = hidden unless configured `yes`) so legacy and workspace stay in sync.
- **Keyboard toggle**:
  - Pressing `*` when focus is not inside an `<input>`, `<textarea>`, `<select>`, or `contentEditable` element toggles reason visibility across visible providers (or for the active single provider in zoom/week view), matching the front-desk privacy workflow without touching the mouse.
  - Focusing any provider's `*` header button and pressing `Enter` or `Space` toggles that individual provider.
  - All existing `Alt+<key>` shortcuts (`A` Admin, `B` Billing on month, `C` Calendar, `D` eDoc, `E` Resources, `H` Help, `I` Tickler, `L` Lab, `M` Msg, `N` Month, `O` Con, `P` Pref, `R` Report, `S` Search, `T` Today, `V` ViewAll, `W` Workflow) and `Ctrl+Q` (Logout) are preserved via static JS `keydown` listeners (disabled when typing inside inputs/selects).
- **Privacy-respecting rich mouseover tooltips** (fixing legacy's stale Bootstrap 5 tooltip bug):
  - Hovering an appointment renders the full structured tooltip built exclusively from DOM nodes (`document.createElement` + `textContent`, zero `innerHTML`) with exact legacy icons and ordering:
    1. `fa-solid fa-person` — Patient Name + Age
    2. `fa-regular fa-clock` — Time Range (`HH:mm-HH:mm`)
    3. `fa-regular fa-user` — Appointment Type
    4. `fa-regular fa-circle-question` — Reason Code + Reason
    5. `fa-regular fa-note-sticky` — Appointment Notes
    6. `fa-solid fa-triangle-exclamation` — Active Tickler Note(s)
    7. `fa-solid fa-circle-exclamation` — Patient Alert (`DemographicCust.alert`)
    8. `fa-regular fa-comment` — Patient Notes (`DemographicCust.patientNotesText`)
    9. `fa-regular fa-bell` — Prevention Warnings
  - **Immediate live privacy sync**: When reasons are hidden for a provider (by default `SHOW_APPT_REASON=no` or after toggling `*` by click or key), both the inline `.reason` span **and** sensitive clinical details in the hover tooltip immediately switch to privacy-safe mode (time + name summary only, withholding reason/notes/alerts/ticklers) with no page reload. Toggling `*` back immediately restores both.
- **Complete mouseover parity across the rest of the page**:
  - Time axis slot: `HH:mm AM - HH:mm AM` range tooltip.
  - Template code strip: `ScheduleTemplateCode.description` + booking-confirmation rule hint.
  - Status icon / short letters: localized status name.
  - Inline badges: `!` (tickler note), `A` (patient alert), `N` (patient notes), `*` (`ver == "##"`), `$` (`FS` roster), `#` (`NR`/`PL` roster), `stop_sign.png` (prevention warnings), multisite colour bar (site name), `cake.gif` (Happy Birthday), Forms / eForms / QuickLinks (full untruncated name, or red `"WARNING-The health number is exposed in <name>"` tooltip when `${demographicHin}`/`${demographicVer}` is substituted).
  - Provider header buttons (`W`, `DS`, `S`, radio `FlipView`, provider name zoom, `*` expand reason), top-bar `Dashboard` hover dropdown (plus click/keyboard focus), and `#486ebd`/white nav hover highlights.

---

## 5. Opt-In Preferences & Routing Seam

### 5.1 Preferences
- Add `UserProperty.SCHEDULE_WORKSPACE_ENABLED = "schedule_open_workspace"` and `UserProperty.SCHEDULE_CONFIRM_RISKY_DRAG = "schedule_confirm_risky_drag"`.
- Optional clinic-wide default in `SystemPreferences` (`schedule_workspace_default_enabled`, default `false`).
- Render toggles in **Preferences → Schedule** (`src/main/webapp/WEB-INF/jsp/provider/providerpreference.jsp`), mirroring ChartSpace's controls in **Preferences → eChart**:
  - **Open Schedule in Modern Calendar (Preview)** (`Yes` / `No`, default `No`)
  - **Confirm before moving billed or cross-provider appointments** (`Yes` / `No`, default `Yes`)
- **Partial-POST wipe protection (`#6911`)**: Persist both properties exclusively inside `ProviderPropertyAction.updateOrCreateProviderProperties(request)` **after** the `if (!isFullPreferenceForm(request)) return;` guard, so legacy `changeGroup`, `changeSite`, and `Find Provider` partial POSTs to `displaymode=updatepreference` can never silently overwrite them.

### 5.2 Routing Seam (`ScheduleViewRoute` + `ViewProviderControl2Action`)
- Wire a thin check into `ViewProviderControl2Action.checkRequest(request, response, loggedInInfo)`.
- Redirect `/provider/providercontrol` → `/schedule/workspace` **only** when ALL conditions pass:
  1. HTTP method is `GET` or `HEAD`
  2. `session.getAttribute("mobileOptimized") == null` and `archiveView` is not `true`
  3. Caller does NOT hold exact active role `er_clerk`
  4. Request does NOT contain `scheduleView=legacy`
  5. `displaymode` is absent/empty (post-login landing), `"day"`, or `"month"` (never `addstatus`, `updatepreference`, `displaymygroup`, `newgroup`, `savedemographicaccessory`, `encountersingle`, etc.)
  6. Caller holds `_day r` (for bare landing / `day`) or `_month r` (for `month`)
  7. Effective schedule workspace preference resolves to `true`
- Carry and strictly validate query parameters (`year`, `month`, `day`, `view`, `viewall`, `weekView`, `provider_no`, `curProvider`, `providerview`, `site`, `scheduleNav`, `record`, `module`) in both directions (`/provider/providercontrol ↔ /schedule/workspace`).
- Update `mainMenu.jsp`'s `NavPath.requestPathMatches` list to include `/schedule/workspace` so the **Schedule** tab highlights as active in `scheduleNav=1` mode.

---

## 6. Backend MVC Architecture (`io.github.carlos_emr.carlos.schedule.workspace`)

All new Struts actions are `@Component` + `@Scope(ConfigurableBeanFactory.SCOPE_PROTOTYPE)` beans mapped by bean name in `src/main/webapp/WEB-INF/classes/struts-scheduling.xml` under `strict-method-invocation="true"`. Every failed privilege check throws `SecurityException("missing required sec object (_object)")` per `scripts/lint/check-security-exception-message-convention.sh`.

### 6.1 Java Components

| Class | Responsibility |
| --- | --- |
| `ScheduleViewRoute` | Pure routing utility: evaluates opt-in eligibility (`UserProperty` → `SystemPreferences` → `false`), builds sanitized workspace and `?scheduleView=legacy` URLs. |
| `ScheduleWorkspaceRequestValidator` | Validates HTTP verb (`GET`/`HEAD` vs `POST`), authenticated `LoggedInInfo`, `_appointment r` + view-specific `_day r`/`_month r` (or `_appointment w` / `_pref w`), and bounded date windows (max 1 day for Day, 7 days for Week, 42 days for Month). |
| `ViewScheduleWorkspaceAction` | `GET`/`HEAD` `/schedule/workspace`. Sets enforcing CSP + `Cache-Control: no-store` + `carlosLinkedScripts=true`, invokes `ScheduleWorkspaceViewModelAssembler`, attaches `schedulePage`, forwards to `/WEB-INF/jsp/schedule/workspace.jsp`. |
| `ScheduleWorkspaceViewModel` | Immutable record holding authorized shell configuration: top-nav links & role flags, active dashboards, pending program waitlist count, clinic messages, available sites/groups (honoring `MyGroupAccessRestriction`, `_team_schedule_only`, multisite privacy), user preferences (`startHour`, `endHour`, `everyMin`, `scheduleNavigationMode`, `weekendsEnabled`, `showReasonDefault`, `autoRefreshSeconds`, `patientNameLength`, `truncateLimit`, `confirmRiskyDrag`), FullCalendar locale & license key, password-expiry state, and asset version. |
| `ScheduleWorkspaceViewModelAssembler` | `@Service` assembling `ScheduleWorkspaceViewModel` for `ViewScheduleWorkspaceAction`. |
| `ScheduleWorkspaceEventsAction` | `GET` `/schedule/workspace/events` (user-triggered, resets inactivity timer) and `GET` `/schedule/workspace/poll` (identical handler, separate path added to `LoginFilter.EXEMPT_URLS_FOR_REQUEST_TIMEOUT`). Streams `ScheduleRangeDto` JSON with `Content-Type: application/json;charset=UTF-8`, `Cache-Control: no-store`, `X-Content-Type-Options: nosniff`. |
| `ScheduleResourceResolver` | Single source of truth for visible providers across Day / Week / Month / Timeline: applies `MyGroup` + `MyGroupNoViewOrderComparator`, `MyGroupAccessRestriction`, `_team_schedule_only` (including team members on month via `ScheduleWeekLink`), multisite (`_site_access_privacy` / `_team_access_privacy` / `selectedSite`), single-provider zoom (`view=1`), and `viewall=0` ("hide unscheduled except logged-in provider"). |
| `ScheduleDayDataLoader` | Batched data loader replacing legacy N+1 JSP queries: 1 batch appointment query (`OscarAppointmentDao.findByProvidersAndDateRange`), 1 batch `DemographicDao.getDemographics`, 1 batch `DemographicCustDao.findByDemographicNos`, 1 batch `TicklerDao.findActiveByDemographicNosAndDate` (if `_tickler r`), 1 batch `UserPropertyDAO.getAllProperties` for `ENABLE_APPT_DOC_COLOR`, 1 batch pregnancy check (if `appt_pregnancy=true`), and per-distinct-patient prevention warning load (if `!preventionManager.isDisabled()`). Isolates auxiliary failures into explicit `warnings[]` tokens. |
| `ScheduleMonthLoader` | Loads Month view data: `ScheduleDateDao.search_scheduledate_teamp(...)` provider shifts + `ScheduleHolidayDao` holidays + valid `ScheduleWeekLink` targets + site colors (no individual patient appointment flood). |
| `ScheduleTemplateComposer` | Uses `ScheduleTemplateLoader` + Caffeine-cached `ScheduleTemplateCode` map to coalesce adjacent identical template slots into resource-bound background-event intervals, compute `slotDurationMinutes` (`everyMin`, or finest common period across visible providers when `receptionist_alt_view=yes`, clamped to `{5, 10, 15, 20, 30, 60}`), and emit `confirm` rules (`Yes`/`Day`/`Wk`/`Onc`) + `allowDay`/`allowWeek`. |
| `ScheduleTimeMapper` | Pure static mapper: wall-clock `LocalDate` + `LocalTime` ↔ offset-free ISO strings (`YYYY-MM-DDTHH:mm:ss`); inclusive `end_time` (`+1 min` on read, `-1 min` on write); `23:59` ↔ `24:00` midnight clamp; corrupt legacy row guard (`end < start` or `null` → non-editable clamped display + warning flag). |
| `ScheduleAppointmentDtoAssembler` | Applies `AppointmentPatientAccess` (emitting a PHI-free non-editable `"Occupied (Restricted)"` block if denied), unassigned `.NAME` rules (`demographicNo == 0`), exact appointment count exclusions (`C, CS, CV, N, NS, NV`, `demographicNo == 0`, out-of-site), 3-way billing link (`B` / `=B` / `-B`), `AppointmentQuickLinks.allowed` + `hinExposed` warning, and all badges/tooltips. |
| `ScheduleWorkspaceMutationAction` | `POST`-only (`application/x-www-form-urlencoded` + `CSRF-TOKEN` header + `X-Requested-With: XMLHttpRequest`) returning JSON:<br>• `/schedule/workspace/status` → `AppointmentStatusTransitionService.transition(...)` (`200` updated DTO or `409 STALE_STATUS` / `403` / `404`).<br>• `/schedule/workspace/move` → validates `_appointment w`, target provider/site visibility, template `confirm` acknowledgement when required, wall-clock bounds, and delegates to `ScheduleManager.updateAppointment(loggedInInfo, id, expectedVersion, ...)` (row lock, optimistic version check, atomic archive, `LogAction`, `EventService`). Returns updated DTO + new `editVersion`, or `409 STALE_VERSION` / `403` / `404` / `422`.<br>• `/schedule/workspace/context` → updates active group/site (`SiteChoice.offeredOrNull`), persisting `ProviderPreference` + refreshing `SessionConstants.LOGGED_IN_PROVIDER_PREFERENCE` and `site_selected` when `_pref w` is held, or returning `{persisted: false, sessionOnly: true}` explicitly if `_pref w` is absent. |
| `ScheduleWorkspaceTabAlertsAction` | `GET` `/schedule/workspace/tabAlerts` (added to `LoginFilter.EXEMPT_URLS_FOR_REQUEST_TIMEOUT`). Checks each tab's privilege server-side (`_appointment.doctorLink`, `_msg`, `_tickler`, `_con`) and returns JSON counts (zero HTML injection). |
| `ScheduleReferenceCache` | Bounded Caffeine caches (5-minute TTL, retryable on miss/failure, invalidated on admin edits) strictly for non-PHI reference data: `ScheduleTemplateCode` map, `LookupList` `"reasonCode"` map, and `AppointmentStatus` definitions. |

### 6.2 Batch DAO Additions (Existing DAOs, Existing License Preserved)
1. `OscarAppointmentDao` / `OscarAppointmentDaoImpl`: `findByProvidersAndDateRange(Collection<String> providerNos, Date startDate, Date endDate, Integer programId, String selectedSite)` — parameterized HQL preserving `status <> 'D'`, program/site filters, and `ORDER BY appointmentDate, providerNo, startTime, status DESC`, chunked for large groups.
2. `DemographicCustDao` / `DemographicCustDaoImpl`: `findByDemographicNos(Collection<Integer> demographicNos)` — parameterized batch lookup returning `Map<Integer, DemographicCust>` (or `List<DemographicCust>`).
3. `TicklerDao` / `TicklerDaoImpl`: `findActiveByDemographicNosAndDate(Collection<Integer> demographicNos, Date serviceDate)` — parameterized batch lookup matching `search_tickler` active status/date semantics.

### 6.3 Filter & Struts Wiring
- `LoginFilter.EXEMPT_URLS_FOR_REQUEST_TIMEOUT`: add `"/schedule/workspace/poll"` and `"/schedule/workspace/tabAlerts"` (do **not** exempt `/schedule/workspace/events` or `/schedule/workspace`).
- `struts-scheduling.xml`: add explicit actions for `schedule/workspace`, `schedule/workspace/events`, `schedule/workspace/poll`, `schedule/workspace/status`, `schedule/workspace/move`, `schedule/workspace/context`, `schedule/workspace/tabAlerts` with `<allowed-methods>` where non-`execute` methods are used.

---

## 7. Frontend Architecture & FullCalendar v7.2.0 Assets

### 7.1 Vendored Assets (`src/main/webapp/library/fullcalendar/7.2.0/`)
- `fullcalendar-all.global.min.js` (MIT)
- `fullcalendar-scheduler-all.global.min.js` (AGPL-3.0)
- `theme-classic.global.min.js` (MIT)
- `skeleton.css` + `theme-classic.css` (MIT)
- `locales/{fr,es,pl,pt-br}.global.min.js` (MIT; conditionally loaded per `request.locale`)
- Upstream `LICENSE-MIT.txt` and `LICENSE-AGPL-3.0.txt`

### 7.2 First-Party Assets (all SHA-384 SRI pinned & verified by `scripts/schedule-workspace-integrity.js`)
- `src/main/webapp/WEB-INF/jsp/schedule/workspace.jsp` — scriptlet-free EL/JSTL shell, includes `/WEB-INF/jspf/csrf-token.jspf`, hidden `data-label` i18n dictionary (matching `chartSpace.jsp`).
- `src/main/webapp/css/schedule-workspace.css` — CARLOS palette & compact single-line density overrides using FullCalendar v7 class hooks and CSS variables, plus `@media print` rules complementing `@fullcalendar/adaptive`.
- `src/main/webapp/js/schedule-workspace/workspace-api.js` — `fetch` client with `AbortController` + request sequence guard, `await window.csrfTokenReady` (with `fetchCsrfToken` fallback), `URLSearchParams` POSTs, and explicit `401`/`403`/`409`/`422`/`5xx` + HTML-login-redirect detection.
- `src/main/webapp/js/schedule-workspace/workspace-renderers.js` — pure DOM builders (`createElement` + `textContent`) for `resourceDayHeaderContent`, `resourceCellContent`, `slotHeaderContent`, `backgroundEventContent`, `eventContent`, Month shift cells, mini-month strip, and privacy-aware hover tooltips.
- `src/main/webapp/js/schedule-workspace/workspace-calendar.js` — FullCalendar v7 `Calendar` initialization (`timeZone: 'local'`, `headerToolbar: false`, `slotEventOverlap: true`, `tableHeaderSticky: true`, `footerScrollbarSticky: true`, `scopeClass: 'sw-scope'`), Day / Single-Provider Zoom / Week / Month / Timeline view switching, `dateClick` / `select` booking with template `confirm` prompts, `eventDrop` / `eventResize` with confirmation guardrails and `info.revert()` on cancel/conflict, and idle-aware background polling (`/schedule/workspace/poll`, paused while dragging, modal open, or tab hidden).
- `src/main/webapp/js/schedule-workspace/workspace-toolbar.js` — `#firstTable` navigation honoring `ScheduleNav` (`popup`/`tab`/`focused` + Alt-click), `#ivoryBar` quick jumps (`M-/W-/multiplier/W+/M+ | 2W 4W 3M 6M`), `CalendarPopup` launcher, Cancelled toggle, `View All / Sched` toggle, Group/Site selectors, `Find Provider`, `DS` (`ViewReportdaysheet`), Quick Search typeahead + `FindNextAvailableSlot` (`carlosPendingAppt`), Clinic Messages banner, `*` reason toggle (click + key), and all `Alt+<key>` / `Ctrl+Q` shortcuts.
- `src/main/webapp/js/schedule-workspace/workspace-sync.js` — exposes `window.refresh()` (in-place `refetchEvents()`), `window.refresh1()` (reloads via `/provider/providercontrol` so preference changes/opt-out apply cleanly), `window.applyScheduleNavigationPreference()`, `storeApptNo()` (`POST /provider/ViewStoreApptInSession`), `BroadcastChannel('carlos_schedule_refresh')`, `BroadcastChannel('carlos_schedule_navigation_mode')`, and `/schedule/workspace/tabAlerts` badge polling.

---

## 8. Failure-Mode & Clinical Safety Matrix

| Failure / Edge Case | Guaranteed Behavior |
| --- | --- |
| Concurrent edit/move/status transition | Server locks row, checks `editVersion` / `currentStatus`, returns `409`. Client calls `info.revert()`, displays non-blocking conflict banner, and refetches. |
| Session timeout while open | `workspace-api.js` detects `401` or non-JSON `/login` redirect, pauses polling, and displays **"Session expired — Sign in again"** banner. |
| Missing/stale CSRF token on POST | Awaits `window.csrfTokenReady`; on rejection/403, reverts UI, shows error banner with Reload button — never claims success. |
| Partial auxiliary load failure (preventions, ticklers, clinic messages, tab alerts) | Core schedule still renders; JSON includes `warnings[]`; UI shows non-blocking warning banner with Retry so failures never look like "no alerts/warnings." |
| Out-of-order responses from rapid clicking | `AbortController` cancels prior in-flight requests and monotonic sequence counter discards stale responses. |
| Read-only user (lacks `_appointment w`) | `editable: false`, `selectable: false`, status badges non-interactive; server enforces `_appointment w` independently. |
| User lacks `_pref w` on group/site switch | Switches active view in session scope without 500 error; UI shows non-blocking notice ("View filter changed for this session only"). |
| Restricted patient (`AppointmentPatientAccess` denies) | Rendered as non-interactive PHI-free **"Occupied (Restricted)"** block (`restricted: true`, `editable: false`, zero PHI/tooltips/links) to prevent both PHI leakage and accidental double-booking. |
| Corrupt legacy appointment (`end_time < start_time` or `null`) | Clamped for safe visual display, marked `editable: false` with warning indicator; clicking opens `editappointment` to repair. |
| Unscheduled provider when `viewall=0` | Hidden except logged-in provider (exact legacy parity); empty group falls back to logged-in provider. |
| Risky drag (billed `B`, cross-provider, template `Yes`/`Day`/`Wk`/`Onc`, double-book) | Explicit confirmation modal (cancel → `info.revert()`); server independently re-validates privileges, site, provider access, and template rules. |
| User disables workspace in Preferences | `providerupdatepreference.jsp` invokes `opener.refresh1()` → navigates to `/provider/providercontrol` → lands cleanly on legacy schedule. |

---

## 9. Single-PR Commit Roadmap

All commits land in this single PR in reviewable order:

1. **Commit 0 (this commit):** Implementation plan (`docs/superpowers/plans/2026-12-21-schedule-workspace-fullcalendar.md`).
2. **Commit 1 — Batch DAO queries & tests:** Add parameterized batch queries to `OscarAppointmentDao`, `DemographicCustDao`, and `TicklerDao` + integration tests.
3. **Commit 2 — Vendor FullCalendar v7.2.0 & SRI tooling:** Vendor FullCalendar v7.2.0 assets + licenses under `webapp/library/fullcalendar/7.2.0/`, add `scripts/schedule-workspace-integrity.js`, Node unit test, `release-2026.08-node-cases.json` entry, and `debian/copyright` notice.
4. **Commit 3 — Opt-in preference, routing seam & filter exemptions:** Add `UserProperty` constants, `ProviderPropertyAction` full-form-guarded persistence, `providerpreference.jsp` controls, `ScheduleViewRoute`, `ViewProviderControl2Action.checkRequest` hook, `LoginFilter` exemptions (`/schedule/workspace/poll`, `/schedule/workspace/tabAlerts`), `mainMenu.jsp` active-tab match, and unit tests.
5. **Commit 4 — Backend MVC read stack:** Implement `ScheduleWorkspaceRequestValidator`, `ScheduleResourceResolver`, `ScheduleTimeMapper`, `ScheduleReferenceCache`, `ScheduleTemplateComposer`, `ScheduleDayDataLoader`, `ScheduleMonthLoader`, `ScheduleAppointmentDtoAssembler`, `ScheduleWorkspaceViewModel`, `ScheduleWorkspaceViewModelAssembler`, `ViewScheduleWorkspaceAction`, `ScheduleWorkspaceEventsAction`, `ScheduleWorkspaceTabAlertsAction`, Struts XML mappings, and unit/integration tests.
6. **Commit 5 — Backend MVC mutation stack:** Implement `ScheduleWorkspaceMutationAction` (`/status`, `/move`, `/context`) backed by `AppointmentStatusTransitionService` and `ScheduleManager.updateAppointment`, plus unit/integration tests covering `409` conflicts, privilege refusals, restricted patients, midnight boundaries, and multisite privacy.
7. **Commit 6 — Scriptlet-free JSP shell & CARLOS-faithful CSS:** Add `WEB-INF/jsp/schedule/workspace.jsp` and `css/schedule-workspace.css` preserving exact legacy color tokens, compact rows, and `@media print`.
8. **Commit 7 — Modular static JS & FullCalendar v7 integration:** Add `js/schedule-workspace/workspace-{api,renderers,calendar,toolbar,sync}.js`, run `scripts/schedule-workspace-integrity.js --write`, and add Node unit tests for `ScheduleTimeMapper` / renderer DOM safety / reason-toggle privacy sync / API error handling.
9. **Commit 8 — 5-locale i18n, docs & Playwright E2E:** Add synchronized keys across `oscarResources_{en,fr,es,pl,pt_BR}.properties`, user/developer docs under `docs/schedule-workspace/`, Playwright E2E suite (legacy non-regression + workspace Day/Week/Month/Timeline, `*` reason toggle click+key, mouseover privacy sync, drag/resize/status/conflict, Quick Search, `Open legacy schedule`, zero CSP violations, zero console errors, zero external network requests).
10. **Commit 9 — Full verification & coverage floor updates:** Run full CI checks (`check-encoder-null-safety.sh`, `check-security-exception-message-convention.sh`, `check-bdd-test-naming.sh`, `check-struts-dtd.sh`, `relicense_gpl3_headers.py --check`, `check_gpl2_only_compliance.py --zero-allowlist`, `run-node-release-tests.js`, Maven JUnit 5 + JaCoCo coverage floors in `scripts/coverage/floors/`).

---

## 10. Open Review Questions (Before Commit 1)

1. **Restricted patient slots**: Confirm rendering as a non-interactive, PHI-free **"Occupied (Restricted)"** block (prevents accidental double-booking without leaking PHI) rather than silently omitting the slot.
2. **Horizontal Timeline view (`resourceTimelineDay`)**: Confirm including `Timeline` alongside `Day | Week | Month` in the workspace view switcher (helpful for 8+ provider clinics; stays out of the way when unused).
3. **Preference & route naming**: Confirm **"Open Schedule in Modern Calendar (Preview)"** in Preferences → Schedule, package `io.github.carlos_emr.carlos.schedule.workspace`, and route prefix `/schedule/workspace`.
