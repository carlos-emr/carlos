# admin-2: scratch pad, appointment statuses and types, calendar pop-up

Form of `differences.md`. "Before" is the Struts version unless something else is said. Classes are named without `Controller`; pages lie below `src/main/webapp/WEB-INF/jsp`.
**The lines for the comparison are not written, and the recordings were looked through for entry 4 only. The tests named here ran on the final base: those of entries 1 and 2 passed. Entries 3 and 4 had seven wrong expectations, which are corrected and not run again.**

- admin-2-1 Scratch pad (`Scratch`). `/Scratch` is the page and its save; `/ScratchShowVersion`, `/ScratchListVersions`, `/ScratchDeleteVersion` are the rest.
  - Missing or unreadable number, missing text: 400 as before, now with the general error page and not JSON. A failed save or delete: 500 with an incident number, before 500 with JSON. The user reads the same sentence, because the page shows its own text for any failure.
  - A version that does not exist or belongs to another user: 404 as before, now with the error page. An `id` of 0 or less for a version: 404, before 400.
  - The list of versions needs `offset`, `limit` and `historyDay`; the page always sends them.
  - `providerNo` of the save is not read any more: the pad is always that of the signed-in user. No page has sent it.
  - The language of the page is that of the answer, not that of the browser. `method=save` is gone, nobody sent it.
  Tests: `ScratchControllerUnitTest`, `ScratchPadJspIntegrationTest`.
- admin-2-2 Appointment statuses (`AppointmentStatus`): `/appointment/apptStatusSetting` is the list; `…Edit` (GET), `…Save`, `…Reset`, `…SetActive` (POST).
  - `dispatch=modify` at the old address: 400. A POST to the old address: 405.
  Tests: `AppointmentStatusControllerUnitTest`, `AppointmentStatusJspIntegrationTest`.
- admin-2-3 Appointment types (`AppointmentType`): `/appointment/appointmentTypeAction` is the list with an empty form; `/appointment/appointmentTypeEdit` (GET), `…Save`, `…Delete` (POST).
  - Unknown `oper`: 400, before a message in the list. Missing or unreadable number for edit and delete: 400, before a message. Both send the number as `no`.
  - Unknown or unreadable `id` in a save: "Appointment type does not exist".
  - The duration is read as a number of the user's language (`1,440` is accepted) and comes back in its plain form. The notice appears on the list only, once.
  - The firewall rule for the reason and the notes (1171, and the list of 1099) names `appointmentTypeSave`.
  Tests: `AppointmentTypeControllerUnitTest`, `AppointmentTypeListJspIntegrationTest`.
- admin-2-4 Calendar pop-up (`CalendarPopup`, before `ViewOscarCalendarPopup`), `/calendar/oscarCalendarPopup`.
  - Missing or unreadable `year`, `month` or `delta`: 400, before 500. The recordings show the 500.
  - Missing `type`: the date goes into the field for the service date, as with an unknown one; before 500.
  Tests: `CalendarPopupJspIntegrationTest`.
- admin-2-5 `/admin/ProviderUpdate`. If the save fails, nothing is stored and the general error page with an incident number appears; before, the page "update failed" with the provider number, status 200. With shared sites on, a request without the field
  `sites` is a 400; before, it took every site from the provider that the administrator may assign. The page always sends the field, also when every box is cleared. The billing centre, the official names and the sites are stored together with
  the record or not at all. Recordings: not seen.
- admin-2-6 The names of the roles. In English, the message for a name that cannot be saved is "You can NOT save the role" without the red colour of "NOT", as in the other four languages. A text that Java code names has no markup.
  Test: `RoleJspIntegrationTest`, `MessageMarkupUnitTest`.

## Found, not changed

- `appointmentstatussetting.jsp`: the last sentence of the page is in English only.

## Nothing reaches it

- `/calendar/oscarCalendarPopup`: only the links to other months inside the calendar itself lead there.

## Addresses that go

None. The old addresses stay for the page itself and refuse the parameter that chose an operation.
